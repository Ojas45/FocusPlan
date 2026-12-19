# FocusPlan

Monorepo for FocusPlan. Built phase by phase from the roadmap; each phase ends with tests passing,
a deploy, and something real users can use. Don't build ahead of the current step.

## Layout

- `backend/` — Spring Boot 4.2 API, Java 21, Maven (`./mvnw`). Package root `com.focusplan`.
  - `config/` — security, CORS, OpenAPI, `AppProperties` (`app.*` settings)
  - `common/error/` — `GlobalExceptionHandler` and the `ApiException` family
  - Feature code goes in its own package per feature (e.g. `com.focusplan.auth`), not by layer.
- `frontend/` — React + Vite + TypeScript. Dev server on :5173 proxies `/api` to :8080.
- `docker-compose.yml` — Postgres 16 for local dev (db/user/password: `focusplan`).

## Commands

The machine has JDK 25 and 27 but no JDK 21; run Maven with JDK 25 (code still targets 21):

```bash
cd backend && JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw test
cd backend && JAVA_HOME=$(/usr/libexec/java_home -v 25) ./mvnw spring-boot:run
docker compose up -d
cd frontend && npm install && npm run dev
cd frontend && npm run build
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
  in `SecurityConfig.PUBLIC_PATHS`; everything else requires auth and returns 401/403 problem JSON.
  Spring's generated default user is disabled.
- **Config** comes from env vars with local defaults: `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`,
  `CORS_ALLOWED_ORIGINS`. Never commit secrets.
- **API**: REST under `/api/...`; OpenAPI at `/v3/api-docs`, Swagger UI at `/swagger-ui.html`.

## Testing conventions

- Controller/error behaviour: `@WebMvcTest` + `@Import(SecurityConfig.class, ...)` + MockMvc.
- Anything touching the database: Testcontainers Postgres (`postgres:16-alpine`) with
  `@ServiceConnection`; no H2.
- Test logging is WARN-only (`src/test/resources/logback-test.xml`); keep test output quiet.
