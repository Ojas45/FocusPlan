# FocusPlan

Monorepo: Spring Boot 4.2 / Java 21 API in `backend/`, React + Vite + TypeScript in `frontend/`.

## Run locally

```bash
docker compose up -d                 # Postgres 16 on :5432 (db/user/pass: focusplan)
cd backend && ./mvnw spring-boot:run # API on :8080, Swagger UI at /swagger-ui.html
cd frontend && npm install && npm run dev   # UI on :5173, proxies /api -> :8080
```

## Test

```bash
cd backend && ./mvnw test
```

Integration tests use Testcontainers (Postgres 16) and are skipped when Docker isn't running.

## Conventions

- Errors are RFC 9457 problem JSON (`application/problem+json`) via `GlobalExceptionHandler`.
  Throw `ResourceNotFoundException`, `ConflictException` or `BadRequestException` from services.
- Schema changes only through Flyway migrations in `backend/src/main/resources/db/migration`
  (Hibernate runs with `ddl-auto: validate`).
- No Lombok. Jackson 3 (`tools.jackson.*`; annotations stay `com.fasterxml.jackson.annotation`).
- Boot 4 uses per-feature starters: add `spring-boot-starter-<x>` and its `-test` twin, not the old `-web`.
- Config via env vars: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`, `JWT_SECRET`.

## API

- `POST /api/v1/auth/signup` `{email, password, timezone}` → 201 user
- `POST /api/v1/auth/login` `{email, password}` → access token (15 min) + refresh token (7 days)
- `POST /api/v1/auth/refresh` `{refreshToken}` → new pair; the old refresh token stops working
- `POST /api/v1/auth/logout` `{refreshToken}` → 204
- `GET /api/v1/users/me` with `Authorization: Bearer <accessToken>`

### Planner

All dates are the user's local calendar days (`YYYY-MM-DD`); ranges are inclusive and at most 62 days.
Another user's goal, task, block or session always answers 404.

- `GET/POST /api/v1/goals`, `GET/PUT/DELETE /api/v1/goals/{id}` (`?includeArchived=true` to list archived)
- `GET /api/v1/tasks?from=&to=`, `POST /api/v1/tasks`, `GET/PUT/DELETE /api/v1/tasks/{id}`
- `POST /api/v1/tasks/{id}/move` `{date}`, `/complete`, `/skip`, `/reopen`
- `GET /api/v1/time-blocks?from=&to=`, `POST /api/v1/time-blocks`, `PUT/DELETE /api/v1/time-blocks/{id}`
- Every 15 minutes, unfinished tasks from earlier days roll over to the user's new day (in their time zone)
  and `rolledOverCount` goes up by the days skipped.

### Focus

- `POST /api/v1/focus/sessions` `{taskId?, plannedMinutes?}` → 201; 409 if one is already running or paused
- `GET /api/v1/focus/sessions/current` → the session in progress, or 204
- `POST /api/v1/focus/sessions/{id}/pause`, `/resume`, `/end`
- Time is computed on the server only; `focusedSeconds` is as of `serverTime`. Sessions untouched for
  3 hours (`app.focus.stale-after`) are marked `ABANDONED` and never count as focus.

### Stats

- `GET /api/v1/stats/today` planned vs focused minutes, tasks done
- `GET /api/v1/stats/week?start=` focus per day and per goal (default: this week, Monday first)
- `GET /api/v1/stats/streak` current and longest run of days with ≥ 25 focus minutes

### Rooms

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

## Deploy

See [DEPLOY.md](DEPLOY.md) (Render + Neon + Vercel). CI runs on every push: `.github/workflows/ci.yml`.
