# FocusPlan

Plan your day, focus on one thing at a time, and see where the time went.

**Live:** [focus-plan-nine.vercel.app](https://focus-plan-nine.vercel.app) (the API sleeps when idle on a free plan, so
the first request can take a couple of minutes)

![The Today page: a focus summary, the day's tasks and a timer](docs/images/today.jpg)

## What it does

- **Plan:** goals, tasks with estimates and deadlines, a week planner, and an auto-scheduler that fits tasks around your
  busy time. Unfinished tasks roll over to the next day.
- **Focus:** a timer that runs on the server, so closing the tab or switching device never loses time.
- **Rooms:** focus with friends, with live presence, a shared timer and a weekly leaderboard.
- **Tempo, the AI assistant:** answers questions about your plan, breaks goals into tasks, and suggests changes that
  happen only when you press Apply.
- **Progress:** XP, levels, badges, streaks with freezes, and a year heatmap.
- **Calendars:** meetings from Google, Apple or Outlook become busy time, and a private link shows your plan in theirs.
- **Telegram bot:** `/start essay 25`, `/stop`, `/today`, and an evening check-in at the time you pick.

| Planner | Progress |
| --- | --- |
| ![Week planner with tasks on each day](docs/images/planner.jpg) | ![XP, badges and the year heatmap](docs/images/progress.jpg) |

## Architecture

```mermaid
flowchart LR
    Browser["React app<br/>(Vercel)"]
    TG["Telegram"]
    Firebase["Firebase Auth"]
    LLM["AI provider<br/>(Claude, Gemini, Groq, ...)"]

    subgraph API["Spring Boot API (Render)"]
        REST["REST controllers"]
        WS["STOMP over WebSocket"]
        Bot["Telegram webhook"]
        SVC["Services"]
        Relay["Outbox relay"]
        Cons["Consumers:<br/>progress, feed"]
    end

    PG[("Postgres<br/>source of truth")]
    Redis[("Redis<br/>live room state")]
    Kafka[["Kafka<br/>(or in-process)"]]
    Prom["Prometheus + Grafana"]

    Browser -- "HTTPS + JWT" --> REST
    Browser <-- "live rooms" --> WS
    Browser -- "sign-in" --> Firebase
    TG <--> Bot
    REST --> SVC
    WS --> SVC
    Bot --> SVC
    SVC -- "change + event,<br/>one transaction" --> PG
    SVC --> Redis
    SVC --> LLM
    PG --> Relay --> Kafka --> Cons --> PG
    Prom -- "scrapes metrics" --> API
```

The event pipeline is described in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), the endpoints in
[docs/API.md](docs/API.md).

## Tech stack

| Part | Built with |
| --- | --- |
| API | Java 21, Spring Boot 4.2 (Web MVC, Security, Data JPA, WebSocket, Kafka), Flyway |
| Data | Postgres 16, Redis 7, Kafka 4 |
| Web app | React 19, TypeScript, Vite, React Router, CSS modules |
| Sign-in | Firebase Auth to prove who you are, then our own short-lived JWTs and rotating refresh tokens |
| Tests | JUnit 5, Testcontainers (real Postgres, Redis and Kafka), Vitest, Testing Library |
| Operations | Docker, GitHub Actions, Actuator, Prometheus, Grafana; hosted on Render, Neon and Vercel |

## Key design decisions

- **The server owns time.** A session stores when it started and how long it was paused; clients only display it. Two
  tabs, a phone and the Telegram bot always agree.
- **Events go through a transactional outbox.** Finishing a session saves the session and its event in one transaction, so
  XP and streaks can't miss one, even if Kafka is down. Consumers are idempotent, so a repeat changes nothing.
- **Kafka is optional.** The same relay can hand events to consumers in the same process, which is how the free
  deployment runs without a broker.
- **Postgres is the only source of truth.** Redis holds live room state that expires and can be rebuilt. A timer step is a
  compare-and-set in Lua, so two API instances can't both advance it.
- **A day is the user's day.** Rollovers, streaks and check-ins follow each person's own time zone.
- **Refresh tokens are single-use.** Replaying an old one ends every session of that account, unless its replacement was
  never used: then the reply got lost on the way, and the session carries on.
- **The AI suggests, the user decides.** Answers must match a schema and pass validation, and every change goes
  through the same services and ownership checks as a click.
- **The bot is one more client.** It calls the same services as the website. A chat is linked by a one-time code of which
  only the hash is stored, and each Telegram update is handled once.

## Run it locally

You need Docker, a JDK (21 or newer) and Node 24.

```bash
docker compose up -d                        # Postgres, Redis, Kafka
cd backend && ./mvnw spring-boot:run        # API on :8080
cd frontend && npm install && npm run dev   # web app on :5173
```

AI, Firebase sign-in and Telegram are off until you set their keys; everything else works without them. The settings are
listed in [DEPLOY.md](DEPLOY.md).

### Metrics

```bash
docker compose --profile monitoring up -d
```

Grafana opens on the FocusPlan dashboard at [localhost:3000](http://localhost:3000), with no login. Prometheus is on
[localhost:9090](http://localhost:9090).

![Grafana dashboard with request rate, response time, logins and events](docs/images/grafana.jpg)

## Tests

```bash
cd backend && ./mvnw verify    # needs Docker; coverage report in target/site/jacoco/index.html
cd frontend && npm test
```

Without Docker the database tests are skipped, so a green run there doesn't mean much. CI runs everything on each push,
and the build fails if coverage of the core packages drops below its limit.

## Deploy

[DEPLOY.md](DEPLOY.md) has the steps for Render, Neon and Vercel, all on free plans.
