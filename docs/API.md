# FocusPlan API

Base path `/api/v1`. Errors are RFC 9457 problem JSON (`application/problem+json`). Locally, Swagger UI is at
`http://localhost:8080/swagger-ui.html`.

## Sign-in

- `POST /api/v1/auth/signup` `{email, password, timezone}` → 201 user (403 while Firebase is on: sign-up goes through it)
- `GET /api/v1/auth/config` → the public Firebase settings, if Firebase is on (`FIREBASE_PROJECT_ID`, `FIREBASE_API_KEY`)
- `POST /api/v1/auth/signup-check` `{email}` → 204, or 409 if the email already has an account
- `POST /api/v1/auth/firebase` `{idToken, timezone}` → tokens, for a Firebase sign-in with a confirmed email
- `POST /api/v1/auth/login` `{email, password}` → access token (15 min) + refresh token (30 days)
- `POST /api/v1/auth/refresh` `{refreshToken}` → new pair; the old refresh token stops working once the new one is used
- `POST /api/v1/auth/logout` `{refreshToken}` → 204
- `GET /api/v1/users/me` with `Authorization: Bearer <accessToken>`

## Planner

All dates are the user's local calendar days (`YYYY-MM-DD`); ranges are inclusive and at most 62 days.
Another user's goal, task, block or session always answers 404.

- `GET/POST /api/v1/goals`, `GET/PUT/DELETE /api/v1/goals/{id}` (`?includeArchived=true` to list archived)
- `GET /api/v1/tasks?from=&to=`, `POST /api/v1/tasks`, `GET/PUT/DELETE /api/v1/tasks/{id}`
- `POST /api/v1/tasks/{id}/move` `{date}`, `/complete`, `/skip`, `/reopen`
- `GET /api/v1/time-blocks?from=&to=`, `POST /api/v1/time-blocks`, `PUT/DELETE /api/v1/time-blocks/{id}`
- Tasks have `priority` (`HIGH`/`MEDIUM`/`LOW`, default `MEDIUM`) and an optional `deadline` (a local day).
  Time blocks have a `kind`: `PLAN` (default; the only kind that can link a task), `BUSY` or `PREFERRED`, and
  `auto` is true while a block is the scheduler's (editing it makes it the user's).
- Every 15 minutes, unfinished tasks from earlier days roll over to the user's new day (in their time zone)
  and `rolledOverCount` goes up by the days skipped.

## Focus

- `POST /api/v1/focus/sessions` `{taskId?, plannedMinutes?}` → 201; 409 if one is already running or paused
- `GET /api/v1/focus/sessions/current` → the session in progress, or 204
- `POST /api/v1/focus/sessions/{id}/pause`, `/resume`, `/end`
- Time is computed on the server only; `focusedSeconds` is as of `serverTime`. Sessions untouched for
  3 hours (`app.focus.stale-after`) are marked `ABANDONED` and never count as focus.

## Stats

- `GET /api/v1/stats/today` planned vs focused minutes, tasks done
- `GET /api/v1/stats/week?start=` focus per day and per goal (default: this week, Monday first)
- `GET /api/v1/stats/streak` current and longest run of days with ≥ 25 focus minutes, with streak freezes

## Progress (events and gamification)

Actions publish domain events through a transactional outbox to Kafka; idempotent consumers keep stats, XP,
streaks, badges and an activity feed. Design: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

- `GET /api/v1/progress` XP, level, streak (freeze tokens), totals, every badge with `earnedAt` (null if locked)
- `GET /api/v1/progress/heatmap?year=` focus per day for a year (default: this year)
- `GET /api/v1/progress/feed?before=&limit=` activity feed, newest first; pass `nextBefore` for the next page
- Events: `SESSION_COMPLETED`, `TASK_COMPLETED`, `TASK_MISSED` (from rollover), `LEVEL_UP`, `BADGE_EARNED`.
  `app.events.transport` is `kafka` (local default) or `direct` (no broker; production default and tests).

## Calendars

- `GET /api/v1/calendars` `{feedOn, imports: [{id, name, lastSyncedAt, lastError, upcoming}]}`; an import's link is never returned
- `POST /api/v1/calendars/feed` → `{path}`, a new private address (the old one stops working); `DELETE` turns it off
- `GET /api/v1/calendars/feed/{token}.ics` needs no login: planned blocks, and tasks without a time as all-day entries
- `POST /api/v1/calendars/imports` `{url}`: Google, iCloud or Outlook only. Meetings become BUSY blocks with a `calendarId`,
  which can't be edited (409); `POST .../{id}/sync` reads it now, `DELETE .../{id}` removes it and its meetings

## Feedback

- `POST /api/v1/feedback` `{kind: IDEA|PROBLEM|OTHER, message, page?}` → 204; `page` is only a section like `/rooms`; 10 an hour
- `GET /api/v1/feedback`: the newest 200 with the sender's email, for the account in `OWNER_EMAIL`; 404 for anyone else.
  `GET /api/v1/users/me` has `owner: true` for that account

## Telegram

- `GET /api/v1/telegram` `{available, botUsername, linked, reminders, reminderTime}`
- `POST /api/v1/telegram/link` → `{url, expiresAt}`, a one-time `t.me` link (10 minutes); `DELETE` disconnects
- `PUT /api/v1/telegram/settings` `{reminders, reminderTime}` (`HH:mm`, the user's time zone)
- `POST /api/v1/telegram/webhook` is for Telegram only (secret header). Bot commands: `/start <task> <minutes>` (a
  number from `/today`, a name or part of one; an unknown name becomes a task), `/stop`, `/today`, `/help`, `/unlink`.

## Rooms

- `GET /api/v1/rooms`, `POST /api/v1/rooms` `{name}` → 201, `POST /api/v1/rooms/join` `{inviteCode}`
- `GET /api/v1/rooms/{id}` (members with presence, timer, this week's leaderboard), `GET .../members`,
  `GET .../leaderboard?week=`, `POST .../leave` (ownership passes on; the last one out deletes the room)
- Group timer: `POST .../timer` `{focusMinutes, breakMinutes, rounds}` (owner), `DELETE .../timer` (owner),
  `POST .../timer/join`, `POST .../timer/leave`. The server runs the phases and starts and ends real focus
  sessions for everyone in the timer.
- Live updates: STOMP over WebSocket at `/ws` (`Authorization: Bearer` on CONNECT), subscribe to
  `/topic/rooms/{id}`, send `/app/rooms/{id}/ping` every 30 s to stay online. Messages have a `type`:
  `presence`, `online`, `members`, `timer`, `leaderboard`.
- Postgres holds rooms and members; Redis holds only live state (presence, online, timers, leaderboards).

## Scheduling

- `GET/PUT /api/v1/planner-settings` `{dailyFocusLimitMinutes, workStart, workEnd, weeklyReview}` (times `HH:mm`)
- `POST /api/v1/schedule/auto` `{days?, dryRun?}` places unscheduled tasks (to do, dated up to the last day, with
  no plan block from now on) into free time: working hours plus `PREFERRED` blocks (filled first), minus `BUSY`
  and planned blocks, never more than the daily limit. Earliest deadline first, then priority; a task goes in one
  piece when it fits, otherwise in pieces of at least 25 minutes. Each run replaces the scheduler's own future
  blocks; `dryRun` previews without saving. The algorithm is `AutoScheduler` (pure, unit-tested).
- Every 15 minutes, users with a missed auto block (ended, task still to do) are re-planned.

## AI

Behind `LlmClient` (provider-neutral): Claude (`AnthropicLlmClient`, structured outputs, server-side refusal
fallbacks) or any OpenAI-compatible API (`OpenAiCompatibleLlmClient`: Gemini, Groq, xAI, OpenRouter) via `AI_PROVIDER` and
`AI_API_KEY`. Without a key these answer 503 and the rest of the app works. Answers that fail
validation are retried once with the problems listed, then 502. Each user gets `AI_DAILY_LIMIT` (10) requests per
local day, counted in Redis (429 with `Retry-After`); assistant messages have their own allowance,
`AI_CHAT_DAILY_LIMIT` (40).

- `GET /api/v1/ai/status` availability, provider, requests and chat messages left today, estimate ratio
- Assistant, named Tempo in the app (`ai.chat`): `POST /api/v1/ai/chat` `{chatId?, message}` answers from a fresh `PlannerSnapshot` (goals,
  tasks -14..+28 days with short refs like T1/G1, next 7 days of blocks, settings, focus stats; never notes or
  email) plus the chat's last 20 messages. The reply may carry suggested actions (`CREATE_TASK`, `UPDATE_TASK`,
  `COMPLETE_TASK`, `ADD_BLOCK`, `PLAN_WEEK`) stored as PROPOSED on the message; `POST
  /api/v1/ai/chats/{id}/messages/{messageId}/actions/{i}/apply|dismiss` carries one out through the planner services
  (409 if already settled). `GET /api/v1/ai/chats`, `GET|DELETE /api/v1/ai/chats/{id}`; a user keeps up to 50 chats.
- `POST /api/v1/ai/breakdown` `{goal, details?, deadline, goalId?}` proposes tasks (nothing saved);
  `POST /api/v1/ai/breakdown/confirm` `{goalId?, deadline?, tasks}` saves the ones the user kept
- Adaptive estimates: proposals carry `adjustedMinutes`, corrected by the median actual/estimated ratio of the
  user's last 50 finished tasks (90 days, at least 3, pulled toward 1 with few samples, clamped to 0.5–2.5)
- `GET /api/v1/ai/weekly-reviews`, `GET .../{weekStart}`, `POST .../weekly-reviews` `{weekStart?}` (default last
  week, this week on Sunday). Reviews use aggregated numbers only. Users who opt in get one written on Sunday
  from 18:00 local time (hourly job).

## Operations

- `GET /actuator/health` (public), with `/liveness` and `/readiness`
- `GET /actuator/prometheus` with `Authorization: Bearer <METRICS_TOKEN>`; a user's token doesn't work here
- Sign-in endpoints are rate limited per IP, and failed logins per account too; 429 carries `Retry-After`
