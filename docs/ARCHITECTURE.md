# FocusPlan architecture

FocusPlan is one Spring Boot API (`backend/`) and one React app (`frontend/`). Postgres is the source of truth,
Redis holds live room state, and since Phase 5 a Kafka topic carries **domain events** from the parts of the app
where things happen to the parts that keep score.

This document covers the event pipeline and the gamification built on it. Conventions for the rest of the code are
in `CLAUDE.md`.

## Why events

Finishing a focus session used to touch one table. Now it also adds up daily stats, may extend a streak, pays XP,
can unlock badges, and writes to an activity feed. Putting all of that inside `FocusService.end` would couple the
focus timer to every scoring rule, and make a slow or broken rule break the timer.

Instead, the services that change state publish a fact ("session completed") and stop there. Consumers react to
those facts on their own time. Adding a new reaction later (a weekly email, a room announcement) means adding a
consumer, not editing the timer.

## The pipeline

```
  FocusService.end ─┐                 same DB transaction
  TaskService.complete ─┼──▶ outbox_events ──▶ OutboxRelay ──▶ transport ──▶ consumers ──▶ read models
  RolloverService ──┘        (Postgres)        (every 1 s)     Kafka topic     progress     user_daily_stats
                                                               or direct       feed         xp_awards
                                                                                            user_progress
                                                                                            user_badges
                                                                                            activity_feed
```

### 1. Transactional outbox

A service never talks to Kafka directly. It calls `EventOutbox.append(...)`, which inserts a row into
`outbox_events` **in the same transaction** as the change itself (`Propagation.MANDATORY` enforces that there is
one). So:

- if the change rolls back, the event never existed;
- if it commits, the event is guaranteed to be relayed eventually, even if Kafka is down at that moment.

This avoids the classic dual-write bug, where the database commits but the publish fails, or the publish
succeeds but the transaction then rolls back.

The rollover job publishes `TASK_MISSED` in the same SQL statement that moves the tasks: a data-modifying CTE updates
`tasks` and inserts one outbox row per moved task. It stays one set-based statement per time zone, as before.

### 2. Events

| Type | Published by | When | Payload |
| --- | --- | --- | --- |
| `SESSION_COMPLETED` | `FocusService.end` | a session ends as completed | sessionId, taskId, focusedSeconds, startedAt, endedAt, day |
| `TASK_COMPLETED` | `TaskService.complete` | a task goes from not-done to done | taskId, goalId, priority, plannedDate, day |
| `TASK_MISSED` | `RolloverService` (via `TaskRepository.rollOver`) | a task's day passed while it was still to do | taskId, plannedDate, movedTo |
| `LEVEL_UP` | progress consumer | XP crosses a level threshold | level |
| `BADGE_EARNED` | progress consumer | a badge rule is first met | badge |

Every event travels in the same envelope (`DomainEvent`): `eventId`, `type`, `userId`, `occurredAt`, `payload`.
`day` is the user's local date, computed when the event is published (focus belongs to the day the session started).
Payloads hold ids, numbers and dates only, never task titles or notes. The feed looks titles up when it is read,
so renaming or deleting a task is reflected there.

### 3. Relay

`OutboxRelay` runs every second. In a transaction it claims up to 100 due rows with `FOR UPDATE SKIP LOCKED`, hands
each to the transport, and marks it published. `SKIP LOCKED` lets several API instances relay at once without two of
them sending the same row at the same moment.

A row that fails is retried with exponential backoff (2 s, 4 s, 8 s, … up to about 4 min). After 10 attempts it is **parked**:
it stays unpublished with its last error recorded, and an error is logged for a person to look at. Published rows
are deleted after 7 days by `EventsCleanupJob`.

### 4. Transports

`app.events.transport` picks one of two implementations of `EventTransport`:

- **`kafka`** (local default): the relay publishes to the topic `focusplan.events` (3 partitions), **keyed by user
  id**, and waits for the broker's acknowledgement (`acks=all`). Each consumer has its own listener container and
  **its own consumer group** (`focusplan-progress`, `focusplan-feed`), so each sees every event and keeps its own
  offsets. Several API instances share each group's partitions. Keying by user puts each user's events in one
  partition, so one consumer instance handles them in order.
- **`direct`**: no broker. The relay hands each event to every consumer in the same process. Production starts in
  this mode, because the free hosting has no Kafka cluster (see `DEPLOY.md`). Tests use it too.

Both modes have the same guarantees (at-least-once delivery, idempotent consumers), so the consumers don't know
which one is running.

### 5. Idempotent consumers

Kafka, and the relay, deliver **at least once**. A crash between sending and marking, a consumer rebalance, or a
producer retry can all deliver the same event twice. Every consumer is therefore idempotent, in two layers:

1. **Per event** (`IdempotentDelivery`). Each delivery runs in its own transaction that first inserts
   `(consumer, event_id)` into `processed_events` with `ON CONFLICT DO NOTHING`. If the row already existed, the
   event was handled before, and it is skipped. If the consumer then fails, the transaction rolls back, the marker
   goes with it, and the event can be retried. Markers are kept for 30 days, longer than any redelivery window.
2. **Per fact**. Rules that must happen once in the life of the account, whatever events arrive, are keyed by what
   they are about:
   - XP is a ledger (`xp_awards`) keyed by its source: `session:<id>`, `task:<id>`, `day:<date>`. Reopening a task
     and completing it again publishes a second `TASK_COMPLETED` (a new event id), but `task:<id>` has already paid,
     so it adds nothing.
   - Badges are `(user, badge)` rows; follow-up events use ids derived from their content
     (`EventOutbox.idFor("badge", user, badge)`), so even appending them twice is a no-op.
   - Missed tasks use an id derived from `(task, missed day)`, so a rollover that runs twice, or on two instances,
     records one miss.
   - The feed has a unique `(user, event_id)`.

Failures on Kafka are retried by the listener with backoff for about 15 seconds. After that the record goes to the
dead-letter topic `focusplan.events.DLT`, so one bad record can't stall a partition. In direct mode the outbox's
own retry and parking do the same job.

### 6. Consumers

**Progress** (`ProgressConsumer`) handles all three domain events in one transaction per event, in a fixed order:

1. **Stats**: adds to `user_daily_stats` (focus seconds, sessions, tasks completed or missed, per local day).
2. **XP**: writes the ledger entries (one per focused minute up to 120 per session; 10 per task, 15 if high priority;
   20 when a day first reaches 25 focused minutes).
3. **Streak and level**: recomputes the streak from the qualifying days, and stores a snapshot in `user_progress`.
   For each level crossed it appends a `LEVEL_UP` event.
4. **Badges**: evaluates every badge rule against the user's totals, and appends `BADGE_EARNED` for new ones.

The steps share a transaction and a row lock on the user's `user_progress` row, so a badge rule always sees the
stats and streak that the same event just produced, and two events for one user never interleave.

**Feed** (`FeedConsumer`) writes one `activity_feed` row per event, including the `LEVEL_UP` and `BADGE_EARNED`
events the progress consumer produces. Those follow-ups go back through the outbox like any other event: one
consumer's output is another's input.

Both skip events for accounts deleted since (a deleted user's rows cascade away, and nothing is re-created).

### Ordering and consistency

The design doesn't depend on events arriving in order:

- Daily stats are sums, so they commute.
- The streak is a **pure function of the set of qualifying days** (`StreakCalculator`), recomputed from the table
  each time, so a late event for an earlier day still lands in the right place.
- XP is a sum over a ledger whose keys make it a set.

The read models are **eventually consistent**: they usually trail the action by about a second (the relay
interval). The Stats page's streak is computed straight from `focus_sessions` with the same `StreakCalculator`, so
it is correct the moment a session ends. The Progress page computes the live streak from `user_daily_stats` at read
time, so "today" is always today, even before any new event.

### Backfill

Migration `V8` fills `user_daily_stats`, `xp_awards` and `user_progress` from existing sessions and tasks, with the
same XP rules. Users who were here before Phase 5 start with their real history. Badges are awarded on each user's
next event.

## Gamification rules

- **XP**: as above. **Levels**: level *n* starts at 50·*n*·(*n*−1) XP (level 2 at 100, 5 at 1,000, 10 at 4,500), so
  each level needs 100 XP more than the last (`Levels`).
- **Streaks**: a day counts with 25+ focused minutes. Every 7th day in a row earns a **streak freeze** (hold at most
  2). When the next qualifying day comes after a gap, freezes cover the missed days if there are enough;
  otherwise the streak restarts at 1. Covered days keep the streak alive but don't add to it. Today is open: a
  streak whose last day was yesterday, or earlier if freezes will cover the gap, is still current.
- **Badges** (`Badge`): rules over totals (sessions, focus minutes, tasks, best day, longest streak, level). Adding
  one is a new enum constant with its rule; existing users get it on their next event.
- **Heatmap**: one row per active day from `user_daily_stats`, for a calendar year in the user's time zone.

## Running it

- Local: `docker compose up -d` starts Postgres, Redis and a single-node Kafka (KRaft, `localhost:9092`). The API
  defaults to `app.events.transport=kafka`.
- Tests: surefire sets `transport=direct` and switches the relay's cron off; tests call `OutboxRelay.relayPending()`
  directly. `KafkaEventsIntegrationTests` runs the same path through a real broker (Testcontainers), including a
  duplicate delivery.
- Production: `EVENTS_TRANSPORT` defaults to `direct`. To use a hosted Kafka, set `EVENTS_TRANSPORT=kafka` and the
  `KAFKA_*` variables in `DEPLOY.md`. Nothing else changes.
