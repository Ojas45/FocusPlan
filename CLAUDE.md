# FocusPlan

Monorepo for FocusPlan. Built phase by phase from the roadmap; each phase ends with tests passing,
a deploy, and something real users can use. Don't build ahead of the current step.

## Layout

- `backend/` — Spring Boot 4.2 API, Java 21, Maven (`./mvnw`). Package root `com.focusplan`.
  - `config/` — security, CORS, OpenAPI, `AppProperties` (`app.*` settings)
  - `common/error/` — `GlobalExceptionHandler` and the `ApiException` family
  - Feature code goes in its own package per feature (e.g. `com.focusplan.auth`), not by layer.
- `frontend/` — React + Vite + TypeScript. Dev server on :5173 proxies `/api` to :8080.
- `docker-compose.yml` — Postgres 16 (db/user/password: `focusplan`), Redis 7 and Kafka (single KRaft node,
  `localhost:9092`) for local dev; Prometheus and Grafana (`:3000`) with `--profile monitoring`, set up in `monitoring/`.
- `docs/` — `API.md` (endpoints), `ARCHITECTURE.md` (events), `images/` (README screenshots).

## Commands

The machine has JDK 25 and 27 but no JDK 21; run Maven with JDK 25 (code still targets 21):

```bash
cd backend && JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw test
cd backend && JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw spring-boot:run
docker compose up -d
cd frontend && npm install && npm run dev
cd frontend && npm run build
cd frontend && npm test
```

`./mvnw test` must pass before a step is done. Tests that need Postgres use Testcontainers and are
skipped when Docker isn't running — a skip is not a pass for DB work.

## Backend conventions

- **Spring Boot 4 / Spring Framework 7.** Use per-feature starters (`spring-boot-starter-webmvc`,
  `-flyway`, ...) and their `-test` twins. Test slice annotations moved, e.g.
  `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest`. Use `RestTestClient` for
  full-app HTTP tests (not `TestRestTemplate`).
- **Jackson 3**: `tools.jackson.databind.*`. Annotations stay `com.fasterxml.jackson.annotation.*`.
- **No Lombok.** Prefer records for DTOs and config properties; constructor injection only.
- **Errors**: every error response is RFC 9457 problem JSON. Throw `ResourceNotFoundException`,
  `ConflictException` or `BadRequestException` (or a new `ApiException` subclass) from services;
  don't build error responses in controllers. Messages on these exceptions are shown to clients,
  so keep them safe. Unexpected exceptions become a generic 500 and are logged.
- **Validation**: `@Valid` on request bodies; violations come back as 400 with an `errors` list.
- **Database**: schema changes only through Flyway migrations in
  `backend/src/main/resources/db/migration` (`V<n>__<description>.sql`). Hibernate runs with
  `ddl-auto: validate`; never switch it to `update`. Never edit a migration that has been applied;
  add a new one. `open-in-view` is off.
- **Security**: stateless, CSRF off, CORS from `app.cors.allowed-origins`. Public paths are listed
  in `SecurityConfig.PUBLIC_PATHS`; everything else requires a JWT and returns 401/403 problem JSON.
  Spring's generated default user is disabled.
- **Auth** (`com.focusplan.auth`): HS256 JWT access tokens (15 min, `sub` = user id) via Spring's
  resource server; get the current user with `@AuthenticationPrincipal Jwt jwt` →
  `UUID.fromString(jwt.getSubject())`. Refresh tokens are opaque, 30 days, stored only as SHA-256,
  single-use and rotated. A rotated token works again only while its replacement is unused (the reply got lost); any other
  replay revokes all of that user's sessions. The web app keeps the session when the API is unreachable, and retries.
  Firebase (off unless `FIREBASE_PROJECT_ID` + `FIREBASE_API_KEY`) only proves who someone is: `FirebaseTokens` checks
  its ID token (verified email required), `FirebaseAccounts` finds/links/creates the user, and we issue our own tokens.
  With it on, `/auth/signup` is closed. Accounts from before keep `password_hash`; only a Google-owned Gmail sign-in may
  take one over (its password and sessions then stop working), never a clicked confirmation link.
  Passwords are BCrypt (max 72 bytes). Emails are stored lower-cased (`EmailNormalizer`).
- **Time**: inject `java.time.Clock` instead of calling `Instant.now()`, so tests can fix time.
  Users have an IANA `timezone` (validated with `@ValidTimezone`); store instants in UTC.
- **Config** comes from env vars with local defaults: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`,
  `CORS_ALLOWED_ORIGINS`, `JWT_SECRET` (>= 32 bytes; unset locally = random key per run, so tokens
  die on restart; must be set in every deployed environment). Never commit secrets.
- **API**: REST under `/api/...`; OpenAPI at `/v3/api-docs`, Swagger UI at `/swagger-ui.html` (off in `prod`).
- **Current user in controllers**: `@CurrentUserId UUID userId` (resolver in `common/security`). Ownership
  checks live in services: look rows up by `(id, userId)` and answer 404, never 403, for others' data.
- **Scheduled jobs**: `@Scheduled(cron = "${app.<feature>.<job>-cron:...}", zone = "UTC")`, idempotent and
  safe on several instances (set-based SQL or row locks). Tests switch every cron off with `-` in the
  surefire system properties and call the job directly with a fixed `Clock`.
- **Day boundaries**: a user's "day" is a `LocalDate` in their timezone (`UserService.zoneOf`). Focus time
  belongs to the local day the session started. Aggregates (stats) are single SQL queries via `JdbcClient`.
- **Rate limits**: `common/ratelimit` (`RateLimiter` + named `RateLimit`s), in memory, so per instance. Login,
  signup, refresh and account deletion are limited; 429s carry `Retry-After`. Tests run with
  `app.rate-limit.enabled=false` (surefire) and `RateLimitIntegrationTests` switches it back on.
- **Rooms / realtime** (`com.focusplan.rooms`): Postgres is the source of truth for rooms and members; Redis
  (`REDIS_URL`) holds only live, rebuildable state with TTLs (presence, online sets, timer state, weekly
  leaderboard ZSETs written as absolute totals). STOMP at `/ws`, JWT checked on CONNECT and membership on
  SUBSCRIBE (`StompAuthInterceptor`); broadcast through `RoomBroadcaster`. Focus changes reach rooms via the
  `FocusSessionChanged` event; do Redis writes and broadcasts after commit (`AfterCommit`). Timer state changes
  only through the Lua compare-and-set in `RoomTimerService`, so several instances stay safe.
- **AI** (`com.focusplan.ai`): features call `StructuredAi.generate(LlmRequest, Class, validator)`, never a provider
  SDK. `LlmClient` is the provider seam (`AnthropicLlmClient`: official `anthropic-java`, beta Messages with JSON
  schema output and `fallbacks: default`; `OpenAiCompatibleLlmClient` for `AI_PROVIDER=gemini|groq|xai|openrouter` with
  `AI_API_KEY`; `DisabledLlmClient` when the chosen provider has no key → 503). The UI names the provider from
  `/ai/status`. The assistant, Tempo (`ai.chat`), answers from `PlannerSnapshot` (refs like T1/G1, never notes); its
  suggested actions change nothing until applied through the normal planner services. Invalid
  answers retry once with the problems, then 502; refusals are 400. Per-user daily quota in Redis (`AiQuota`; refund
  on 502/503). User text goes inside `<goal>`-style tags and the system prompt says it's data. Send aggregates, not
  task titles, wherever a feature can. Tests use `@MockitoBean LlmClient` (stub `isAvailable()` too).
- **Scheduling** (`com.focusplan.scheduling`): `AutoScheduler` is pure (no clock/DB); `SchedulingService` feeds it and
  replaces only `auto` blocks that haven't started (plus missed ones), under a per-user advisory lock. A user edit
  clears `auto`. Settings live in `planner_settings` (missing row = `app.scheduler.*` defaults).
- **Events** (`com.focusplan.events`, design in `docs/ARCHITECTURE.md`): publish with `EventOutbox.append(...)` inside
  the transaction that makes the change (transactional outbox; never call Kafka directly). `OutboxRelay` sends rows to
  the `EventTransport`: `kafka` (topic `focusplan.events`, keyed by user, one consumer group per `EventConsumer`) or
  `direct` (in process; production default until a broker is set, and tests). Consumers implement `EventConsumer` and
  are run through `IdempotentDelivery` (`processed_events`); anything that must happen once per fact also gets a key
  (`xp_awards.source`, `EventOutbox.idFor(...)`). Payloads carry ids and numbers, never titles or notes. Tests call
  `OutboxRelay.relayPending()`; `KafkaEventsIntegrationTests` uses a real broker.
- **Progress** (`com.focusplan.progress`): XP ledger, `Levels`, `StreakCalculator` (pure; streak freezes), `Badge`
  rules, daily stats, heatmap and feed, all kept by `ProgressConsumer`/`FeedConsumer`. The Stats streak uses the same
  `StreakCalculator` over `focus_sessions`.
- **Telegram** (`com.focusplan.telegram`): off unless `TELEGRAM_BOT_TOKEN`. `TelegramBot` registers a webhook (or polls when
  there's no public address), `TelegramCommands` answers through the normal services, `TelegramJobs` sends check-ins and
  "time's up", claimed with one UPDATE before sending. The token is part of every Telegram URL: only `TelegramApi` may call
  Telegram, and its exceptions never carry a URL or cause. Tests fake `TelegramApi` with `@MockitoBean`.
- **Calendars** (`com.focusplan.calendar`): the feed is a public `.ics` address with a secret token (only its hash is stored).
  Imports are copied into BUSY blocks with a `calendar_id`, replaced whole on every sync and read-only to users; a new meeting
  over an `auto` block replans. Import links are private: never return, log or put them in an error. `CalendarSource` is the
  only list of hosts we fetch from, checked again on every redirect (SSRF). Imported titles never go to the AI. Tests fake
  `CalendarFetcher`.
- **Feedback** (`com.focusplan.feedback`): sent from the sidebar, read at `/feedback` by the one account in `OWNER_EMAIL`
  (`SiteOwner`; blank = nobody; `owner` on `/users/me`). Store only the section of the page, never a full address (invite codes).
- **Metrics**: Micrometer, names start with `focusplan.`; tags are small fixed sets, never ids or emails. Database counts go
  in `DatabaseMetrics`. `/actuator/prometheus` needs `METRICS_TOKEN` (`MetricsSecurityConfig`). New metrics get a panel in
  `monitoring/grafana/dashboards/focusplan.json`.
- **Coverage**: `./mvnw verify` fails if the core packages drop below the JaCoCo limits in `pom.xml`.
- **Production**: `application-prod.yml` reads every secret from env vars with no defaults and requires
  `JWT_SECRET`. CORS origins accept patterns. Deployment steps are in `DEPLOY.md`.

## Frontend conventions

- React 19 + TypeScript + Vite, React Router (`react-router`), Axios. No UI library.
- Styling: plain CSS modules next to each component (`Foo.tsx` + `Foo.module.css`). Use the design
  tokens in `src/index.css` (`var(--surface)`, `var(--accent)`, ...); never hard-code colours, so
  dark mode keeps working. Theme is system/light/dark via `<html data-theme>` (`src/theme`).
- Visual identity: cool slate ink on grey-blue paper, petrol-teal accent, Schibsted Grotesk
  (self-hosted) with tabular figures for times. Block kinds have fixed colours
  (`--block-plan|focus|meeting|break`) and butter `--now` is reserved for "the current time"; reuse
  them wherever days/blocks appear. Avoid generic AI-template tells: no all-caps eyebrow labels,
  no monospace data labels, no `→` in buttons, no identical card grids.
- `/` is the public landing page (`pages/landing`); logged-in users are sent to `/today`.
  Its sections and `/privacy`, `/terms` share `src/site` (`SiteHeader`, `SiteFooter`, `PageTitle` for tab titles). Never invent
  reviews, user numbers or customer logos; sample content is labelled as an example. A new public page also goes in
  `public/sitemap.xml`; the share image is `public/og.png`.
- Calendars and Telegram live on `/connections` (`pages/connections`), not in Settings.
- Playing demos (`src/demos`: plan, Telegram, room) are shared by the landing page and the app. They run on `useSequence`, start when
  in view and show their finished state under reduced motion. The Telegram demo's text matches the bot's real replies.
- Motion: every animation and transition is switched off under `prefers-reduced-motion` (global rule in
  `index.css`); pointer effects (`src/effects/CursorSpray`) run only for a fine pointer. The assistant is called Tempo,
  shown with `TempoMark` (⏱️) next to its name.
- API calls go through `api` in `src/api/client.ts` (base `/api/v1`). It adds the bearer token and,
  on a 401, refreshes once (shared across concurrent requests and, via the Web Locks API, across
  tabs) and retries. Never call the refresh endpoint yourself. Show errors with `describeError`.
- Auth state: `useAuth()` (`src/auth`). Protected routes sit under `<RequireAuth />` in `App.tsx`;
  new app pages go inside the `<AppShell />` route and get a sidebar entry in `layout/navigation.ts`.
- Firebase: only `src/auth/firebase.ts` imports the SDK, loaded on demand by `getFirebase()` (null = off), with in-memory
  state. Login asks our API first, then Firebase. Load it before a click that opens the Google window.
- Sounds: `playSound(event)` in `src/sound`, synthesised with Web Audio; choices live in localStorage (`focusplan.sounds`).
- Voice (`src/voice`): the browser's own speech recognition and voices, so audio never reaches us. Speech only fills Tempo's
  message box; the user presses Send. Hidden where unsupported. Needs `microphone=(self)` in `vercel.json`. A spoken message
  gets a spoken reply; typed ones only if switched on in Settings (`focusplan.readReplies`).
  Text goes through `spokenText` ("25m" is said "25 minutes"). `tempoVoice` picks the best on-device voice; online ones only by choice.
- Tokens live in localStorage (`focusplan.auth`). Show dates/times in the user's `timezone`.
- Checks: `npm run lint`, `npm test` (Vitest + Testing Library), `npm run build`.
- Feature API modules sit in `src/api/` (`planner.ts`, `focus.ts`, `stats.ts`, `rooms.ts`, `ai.ts`, `schedule.ts`,
  `progress.ts`, `telegram.ts`, `calendars.ts`). The Progress page (`pages/progress`) shows XP, streak freezes, badges, the year heatmap and the feed.
  Wall-clock times in the user's zone go through `src/lib/zonedTime.ts` (`zonedToIso`, `formatTimeIn`), never the
  browser's zone. AI screens say what is sent to the AI provider (named by `/ai/status`) next to the button that sends it. Data changed outside a page (the assistant panel) is announced
  with `notifyDataChanged()`; pages that show tasks or blocks reload with `useDataChanged`. Room live updates go
  through `src/rooms` (`connectRoom`, `useRoom`); countdowns use the server's `remainingSeconds` plus
  `performance.now()` since it arrived, never the device clock. Calendar days are
  `YYYY-MM-DD` strings handled by `src/lib/dates.ts` (never `new Date('YYYY-MM-DD')` in local time).
- Focus timing: `useFocusSession()` shows the server's `focusedSeconds` plus time since the response; the
  client never totals time on its own clock. Goal colours are `--goal-<name>` tokens; always show the goal's
  name next to its colour.
- Security headers (CSP, HSTS, ...) live in `frontend/vercel.json`; `npm run preview` serves the build with the
  same headers. CSP allows no inline scripts or `<style>`, so put scripts in files (`public/theme-init.js`) and
  styles in CSS modules; a new API or asset origin must be added to `connect-src`/`img-src` there.
- `/privacy` (`pages/legal`) describes exactly what data the app keeps; update it with any change in data use.
- Production builds read `VITE_API_URL` (the API origin); unset in dev. Page tests use `renderAsUser`
  (`src/test/renderApp.tsx`) with axios-mock-adapter on `api`.

## Testing conventions

- Controller/error behaviour: `@WebMvcTest` + `@Import(SecurityConfig.class, ...)` + MockMvc.
- Anything touching the database: `@Import(TestcontainersConfiguration.class)` (shared
  Postgres 16 container) + `@Testcontainers(disabledWithoutDocker = true)`; no H2.
- Endpoints needing a user in slice tests: `.with(jwt().jwt(j -> j.subject(id)))` and a
  `@MockitoBean JwtDecoder`.
- Test logging is WARN-only (`src/test/resources/logback-test.xml`); keep test output quiet.
