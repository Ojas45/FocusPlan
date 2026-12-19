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
- Config via env vars: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`.
