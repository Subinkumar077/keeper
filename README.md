# Keeper

Keeper is a webhook inbox and delivery desk for a small store team. It saves each
accepted event in PostgreSQL, fans it out into independent deliveries, retries
transient failures, and keeps an attempt history for each destination.

## Start locally (Windows)

Prerequisites: Docker Desktop, Java 21+, Node.js 22+, and PowerShell.

From the repository root, run:

```powershell
powershell -ExecutionPolicy Bypass -File .\start.ps1
```

The script starts PostgreSQL, waits for it to be ready, installs frontend
dependencies if needed, then opens backend and frontend terminals. Demo data is
enabled for the backend.

- App: http://localhost:5173
- Backend health: http://localhost:8080/api/health
- PostgreSQL: `localhost:5433` (`keeper` / `keeper`)

Close the two app terminals to stop them. Stop PostgreSQL with
`docker compose down`; the named database volume is retained.

### Start services separately

```powershell
docker compose up -d db
Set-Location backend
$env:SEED_DEMO = 'true'
.\mvnw.cmd spring-boot:run
```

In another terminal:

```powershell
Set-Location frontend
npm ci
npm run dev
```

The Vite server proxies `/api` to `http://localhost:8080`.

## Configuration

`.env.example` lists the backend process variables. For a frontend API override,
create `frontend/.env.local` with `VITE_API_BASE=http://localhost:8080`; Vite
defaults to the same origin and does not load the repository-root example file.

| Variable | Default | Purpose |
| --- | --- | --- |
| `DATABASE_URL` | `jdbc:postgresql://127.0.0.1:5433/keeper` | PostgreSQL connection |
| `DATABASE_USER` / `DATABASE_PASSWORD` | `keeper` / `keeper` | Local database credentials |
| `PORT` | `8080` | Backend HTTP port |
| `SEED_DEMO` | `false` | Seed sample sources and destinations |
| `KEEPER_WORKER_ENABLED` | `true` | Run the delivery worker |
| `KEEPER_ALLOW_REAL_TARGETS` | `false` | Permit configured HTTP destinations |
| `KEEPER_WORKER_POLL_MS` | `1000` | Worker poll interval |
| `KEEPER_WORKER_BATCH` | `10` | Maximum deliveries claimed per poll |
| `KEEPER_WORKER_CONCURRENCY` | `6` | Global delivery concurrency |
| `KEEPER_LEASE_SECONDS` | `30` | Minimum lease duration |
| `KEEPER_RETRY_BASE_SECONDS` | `5` | Retry backoff base |
| `KEEPER_RETRY_MAX_SECONDS` | `120` | Retry backoff cap |
| `KEEPER_RETRY_JITTER` | `0.2` | Retry jitter fraction |
| `KEEPER_LEASE_REAPER_INTERVAL_MS` | `15000` | Expired lease scan interval |
| `VITE_API_BASE` | empty | Optional frontend API base URL |

## Checks

```powershell
Set-Location backend
.\mvnw.cmd test
Set-Location ..\frontend
npm run build
```

## Deployment and known limitations

### Live demo

- App: https://keeper-gxkn.onrender.com/events
- Backend health: https://keeper-gxkn.onrender.com/api/health

### Deploy on Render

The root `render.yaml` is a Blueprint for one Docker web service and one
PostgreSQL database. The Docker image builds the frontend and serves it from the
backend, so do not create a separate frontend service.

1. Push the repository to GitHub.
2. In the [Render Dashboard](https://dashboard.render.com), choose **New**
   then **Blueprint**.
3. Connect `Subinkumar077/keeper`, select the `main` branch, and continue.
4. Review the `keeper` web service and `keeper-db` database from `render.yaml`,
   then click **Apply**. Keep the web service and database in the same region.
5. Wait for the database and first deploy to finish. Render supplies
   `DATABASE_URL`; the blueprint enables sample data with `SEED_DEMO=true`.
6. Open the web service's `onrender.com` URL and check its `/api/health` path.

The live demo uses Render's free web service and PostgreSQL. The web service
spins down after 15 minutes without traffic and can take about a minute to wake.
The HTTP API and delivery worker run in that same process, so while it sleeps
the app cannot accept new webhooks and queued delivery retries pause. Recovery
of requests sent during downtime depends on the provider retrying them before
its own retry window expires. Free PostgreSQL expires 30 days after creation.
This setup is for a demo, not an always-on, no-loss production guarantee.

The demo has no authentication and uses one shared workspace; anyone who can
reach it can view events and change simulated destinations. Destinations are
simulated by default. Keep `KEEPER_ALLOW_REAL_TARGETS=false` unless the
instance is private and its destination URLs have been reviewed.
