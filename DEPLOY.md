# Deploying FocusPlan

Three free-tier services:

| Part | Where | What runs |
| --- | --- | --- |
| Database | [Neon](https://neon.tech) | Postgres 16 |
| Live state | [Render](https://render.com) Key Value | Redis-compatible cache for rooms (presence, timers, leaderboards) |
| API | [Render](https://render.com) | `backend/Dockerfile` (Spring Boot, `prod` profile) |
| Web app | [Vercel](https://vercel.com) | `frontend/` built with Vite |

Do the steps in this order: each one needs a value from the one before.

## Before you start

- Push the repository to GitHub. CI (`.github/workflows/ci.yml`) should be green on the branch you deploy.
- Pick names now. In this guide the API is `focusplan-api.onrender.com` and the site is
  `focusplan.vercel.app`; use your own wherever these appear.
- Generate the JWT signing secret once, and keep it in a password manager, not in the repo:

  ```bash
  openssl rand -base64 48
  ```

## 1. Database: Neon

1. Create a project. Choose **Postgres 16** and the region closest to where you'll run Render.
2. Create a database `focusplan` (or use the default `neondb`).
3. Open **Connection details**, pick **Java**, and turn **off** "Pooled connection". Flyway migrations
   need a direct connection. Note three values:
   - `DB_URL`: `jdbc:postgresql://<host>.neon.tech/focusplan?sslmode=require`
   - `DB_USERNAME`: the role name
   - `DB_PASSWORD`: the role's password

You don't create any tables yourself. Flyway runs every migration in
`backend/src/main/resources/db/migration` when the API starts.

## 1b. Key Value (Redis): Render

1. **New → Key Value**. Name it `focusplan-redis`, pick the **same region as the API** (Singapore), plan **Free**.
2. Leave **Maxmemory policy** at the default. Nothing in it needs to survive a restart: it only holds live
   room state with expiry times, and leaderboards are rebuilt from Postgres when missing.
3. Once it's live, copy its **Internal Key Value URL** (`redis://red-...:6379`). It's only reachable from
   services in the same Render region, so it needs no password; that's the value for `REDIS_URL` below.

## 2. API: Render

1. **New → Web Service**, connect the GitHub repository.
2. Settings:
   - **Root directory**: `backend`
   - **Runtime**: Docker (Render finds `backend/Dockerfile`)
   - **Instance type**: Free is enough to start; it sleeps when idle, so the first request after a pause
     takes ~30–60 s.
   - **Health check path**: `/actuator/health/readiness`
3. **Environment variables** (all required; the app refuses to start if one is missing):

   | Variable | Value |
   | --- | --- |
   | `SPRING_PROFILES_ACTIVE` | `prod` (already the image default, set it anyway to be explicit) |
   | `DB_URL` | from Neon, with `?sslmode=require` |
   | `DB_USERNAME` | from Neon |
   | `DB_PASSWORD` | from Neon |
   | `JWT_SECRET` | the secret you generated (at least 32 bytes) |
   | `CORS_ALLOWED_ORIGINS` | `https://focusplan.vercel.app,https://focusplan-*.vercel.app` |
   | `REDIS_URL` | the Key Value's internal URL (`redis://red-...:6379`) |
   | `AI_PROVIDER` | optional: `gemini`, `groq`, `xai`, `openrouter` or `anthropic` (default) for the AI planner (see below) |
   | `AI_API_KEY` | the key for `gemini` / `groq` / `xai` / `openrouter` |
   | `ANTHROPIC_API_KEY` | the key for `anthropic` |
   | `FIREBASE_PROJECT_ID` | optional: turns on confirmed emails and Google login (see 2b) |
   | `TELEGRAM_BOT_TOKEN` | optional: turns on the Telegram bot (see 2c). A secret |
   | `SITE_URL` | optional: the website's address, linked from the bot's messages |
   | `OWNER_EMAIL` | optional: the email of your own FocusPlan account. Only it sees **Feedback inbox** in the sidebar. Sign up with it first; blank = feedback is stored but nobody can read it in the app |
   | `METRICS_TOKEN` | optional: a long random value that lets Prometheus read `/actuator/prometheus` (see 2d). A secret |
   | `FIREBASE_API_KEY` | the web API key of the same Firebase project; set both or neither |

   Optional: `DB_POOL_SIZE` (default 5), `AI_MODEL` (default per provider: `claude-opus-5-5`, Gemini `gemini-3.5-flash-lite`, Groq
   `openai/gpt-oss-120b`, xAI `grok-4-fast`, OpenRouter `z-ai/glm-5.3:free,nvidia/nemotron-3.5-super-vl:free`;
   for OpenRouter a comma-separated list is tried in order), `AI_BASE_URL`, `AI_EFFORT` (how much the model thinks first:
   `low`, `medium` or `high`; sent to Gemini/Groq/xAI as `reasoning_effort` and dropped if the model rejects it;
   blank = Claude `medium`, others their own default), `AI_DAILY_LIMIT` (AI requests per user per day, default 10),
   `AI_CHAT_DAILY_LIMIT` (assistant messages per user per day, default 40), and the event settings below. Render sets
   `PORT` itself and the app listens on it.
4. Deploy. In the logs, look for Flyway applying the migrations and `Started FocusPlanApplication`.
5. Check it: `https://focusplan-api.onrender.com/actuator/health` should return `{"status":"UP",...}`.

Notes:
- `JWT_SECRET` must stay the same across deploys. Changing it logs everyone out once.
- With the `prod` profile, Swagger UI and `/v3/api-docs` are switched off.
- Rooms use a WebSocket at `wss://<api>/ws`. Its allowed origins are the same `CORS_ALLOWED_ORIGINS`, and the
  site's CSP (`frontend/vercel.json`, `connect-src`) must list the `wss://` origin of the API.
- On the free plan the API sleeps when idle; an open room reconnects by itself once it wakes.
- AI features: pick a provider and set its key on Render. Without a key, goal breakdown and weekly reviews
  answer 503 and say so in the app; everything else works.
  - Google Gemini (free tier): `AI_PROVIDER=gemini`, `AI_API_KEY` from Google AI Studio (API keys). On the free
    tier Google uses requests to improve its products; the privacy page says so.
  - Groq (free tier): `AI_PROVIDER=groq`, `AI_API_KEY=gsk_...` from console.groq.com.
  - xAI Grok (paid): `AI_PROVIDER=xai`, `AI_API_KEY=xai-...` from console.x.ai.
  - OpenRouter (free `:free` models): `AI_PROVIDER=openrouter`, `AI_API_KEY=sk-or-...`.
  - Claude: `ANTHROPIC_API_KEY` from the Claude Console; uses server-side refusal fallbacks.
  The app names the provider next to every button that sends text to it.
- Events (Phase 5): with no extra settings the API runs `EVENTS_TRANSPORT=direct`. Events still go through the
  Postgres outbox, but the relay hands them to the consumers in the same process, so no Kafka cluster is needed. To
  use a hosted Kafka (Aiven, Confluent Cloud, Redpanda Cloud, ...), set:
  `EVENTS_TRANSPORT=kafka`, `KAFKA_BOOTSTRAP_SERVERS` (`host:port`), `KAFKA_SECURITY_PROTOCOL` (default `SASL_SSL`),
  `KAFKA_SASL_MECHANISM` (default `SCRAM-SHA-256`, or `PLAIN`), and `KAFKA_SASL_JAAS_CONFIG`, for example
  `org.apache.kafka.common.security.scram.ScramLoginModule required username="..." password="...";`.
  `KAFKA_TOPIC_REPLICAS` (default 3) must not exceed the cluster's brokers. The app creates `focusplan.events` and
  `focusplan.events.DLT` itself. Switching back to `direct` at any time is safe: nothing is lost, because the
  outbox is the source of events. The design is in `docs/ARCHITECTURE.md`.
- The second CORS pattern lets Vercel preview deployments call the API. Leave it out if you don't use
  previews.

## 2b. Sign-in: Firebase

Firebase sends the confirmation and password-reset emails and handles Google login. Without it, people sign up with an
unconfirmed email and password, and there is no Google button.

1. In the [Firebase console](https://console.firebase.google.com), create a project (ours is
   `focusplan-79b4d`). Google Analytics isn't needed.
2. **Authentication → Get started → Sign-in method**: enable **Email/Password** (not "Email link") and **Google**.
3. **Authentication → Settings → Authorized domains**: add the site's domain, e.g. `focus-plan-nine.vercel.app`.
4. **Authentication → Settings → User actions**: keep **email enumeration protection** on. Under **Password policy**,
   require at least 8 characters, like the sign-up form.
5. **Project settings → General → Your apps → Web (`</>`)**: register an app (no Hosting). From the config it shows, copy
   `projectId` and `apiKey` to `FIREBASE_PROJECT_ID` and `FIREBASE_API_KEY` on Render.

Both values are public: the browser needs them. Never create or share a service account key; nothing here uses one.
The site's CSP (`frontend/vercel.json`, `frame-src`) names `https://<projectId>.firebaseapp.com`, so change it there if the
project id is different. Accounts made before this keep their password login.

## 2c. Telegram bot

1. In Telegram, message [@BotFather](https://t.me/BotFather): send `/newbot`, then pick a name and a username ending in
   `bot`. It answers with a token.
2. On Render, set `TELEGRAM_BOT_TOKEN` to it, and `SITE_URL` to the website's address. Anyone with the token controls the
   bot, so keep it out of the repo and out of chats; `/revoke` in BotFather replaces it.
3. After the deploy the log says `Telegram bot @... connected (webhook)`. The menu and webhook are set up by the app,
   using `RENDER_EXTERNAL_URL`, which Render provides. On another host set `TELEGRAM_WEBHOOK_URL` to the API's
   `https://` address.
4. On the website: **Connections → Connect Telegram**.

For local development use a **second bot**. Without a public address the app polls, and that removes the live
bot's webhook.

**Evening check-ins on Render's free plan.** A free service stops after 15 minutes without traffic. Messages to the bot wake
it, but nothing does when it's time for a check-in or a "time's up". A check-in is sent by the first run after its time
and before midnight, so it's enough to wake the API in the evening: have a free scheduler such as
[cron-job.org](https://cron-job.org) open `https://<api>/actuator/health` every 10 minutes from 20:50 to 22:00 in your
users' time zone. Don't keep it awake all day: the API looks at the database every second, and a full month of that is
about 186 compute hours, over the 100 a month in Neon's free plan, which suspends the database. A paid Render instance
stays awake by itself, but then the database needs a paid plan too.

## 2d. Metrics

`/actuator/prometheus` answers only to `Authorization: Bearer <METRICS_TOKEN>`, and to nobody while that's unset. To graph
the live API, copy `monitoring/prometheus.yml`, set `scheme: https`, the live host as the target and the token, and run
it anywhere. Scraping counts as traffic, so it keeps a free API awake (see above).

## 3. Web app: Vercel

1. **Add New → Project**, import the same repository.
2. Settings:
   - **Root directory**: `frontend`
   - Framework preset **Vite** (`frontend/vercel.json` already sets the build command, output folder,
     SPA routing and cache headers)
3. **Environment variable**: `VITE_API_URL` = `https://focusplan-api.onrender.com`
   (no trailing slash; it's baked in at build time, so redeploy after changing it)
4. Deploy, then open `https://focusplan.vercel.app`.

If you use a custom domain, add it to `CORS_ALLOWED_ORIGINS` on Render and redeploy the API.

## 4. Smoke test

1. Open the site, create an account, and log in.
2. Add a task on Today, start a focus session, reload the page: the timer continues from the server's time.
3. Open the Planner, move a task to another day, and check Stats.
4. In the browser's dev tools, API calls should go to `focusplan-api.onrender.com` with no CORS errors.

## Updating

- **API**: every push to the connected branch redeploys on Render. New migrations run on startup; never
  edit a migration that has already run in production, add a new `V<n>__...sql` instead.
- **Web app**: every push redeploys on Vercel, and every PR gets a preview URL.

## Troubleshooting

| Symptom | Likely cause |
| --- | --- |
| API exits with `JWT_SECRET must be set` / `at least 32 bytes` | Secret missing or too short on Render |
| API exits mentioning `${DB_URL}` (or `${CORS_ALLOWED_ORIGINS}`, ...) | That variable isn't set on Render |
| `Connection to ... refused` / SSL errors | `DB_URL` is missing `?sslmode=require`, or is the pooled host |
| Browser shows CORS errors | The site's exact origin (scheme + host, no path) isn't in `CORS_ALLOWED_ORIGINS` |
| Site loads but every call fails or hits `/api` on Vercel | `VITE_API_URL` wasn't set at build time; set it and redeploy |
| Reloading `/today` on Vercel gives 404 | `frontend/vercel.json` isn't in the deployed root; check the root directory is `frontend` |
| First request is very slow | Render free instance waking up |
| "AI features aren't set up on this server yet" | No key for the chosen `AI_PROVIDER` on Render (`AI_API_KEY`, or `ANTHROPIC_API_KEY` for Claude) |
| AI requests fail and the log says `404`/`model` | The model id doesn't exist for that provider; set `AI_MODEL` to one listed in its console |
| "Continue with Google" doesn't appear | `FIREBASE_PROJECT_ID` / `FIREBASE_API_KEY` not set on Render |
| The Google window opens and closes with an error | The site's domain isn't in Firebase's authorized domains, or `frame-src` in `frontend/vercel.json` names another project |
| Connections says the bot isn't available | `TELEGRAM_BOT_TOKEN` isn't set, or the log says Telegram rejected it |
| The bot doesn't answer | The API is waking up (about a minute), or a local run with the same token took its webhook; redeploy to set it again |
| Evening check-ins don't arrive | The free API was asleep all evening; see 2c |
| AI requests fail with "The AI service didn't answer" | Key invalid or out of credits; check the API logs and the Console |
