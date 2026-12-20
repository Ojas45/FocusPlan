# Deploying FocusPlan

Three free-tier services:

| Part | Where | What runs |
| --- | --- | --- |
| Database | [Neon](https://neon.tech) | Postgres 16 |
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

   Optional: `DB_POOL_SIZE` (default 5). Render sets `PORT` itself and the app listens on it.
4. Deploy. In the logs, look for Flyway applying the migrations and `Started FocusPlanApplication`.
5. Check it: `https://focusplan-api.onrender.com/actuator/health` should return `{"status":"UP",...}`.

Notes:
- `JWT_SECRET` must stay the same across deploys. Changing it logs everyone out once.
- With the `prod` profile, Swagger UI and `/v3/api-docs` are switched off.
- The second CORS pattern lets Vercel preview deployments call the API. Leave it out if you don't use
  previews.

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
