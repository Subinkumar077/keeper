# AGENTS.md — Keeper

Webhook ingestion, retry, fan-out, and outage recovery for a small store team.

## Stack & Layout

- `/backend` — Java 21, Spring Boot 3, Maven, PostgreSQL, Flyway.
- `/frontend` — React, Vite, TypeScript, plain CSS with CSS custom properties.
- **Data access:** Spring JDBC (`JdbcClient` / `JdbcTemplate`) and hand-written SQL only. **No JPA/Hibernate** so locking queries (e.g., `FOR UPDATE SKIP LOCKED`) stay explicit and readable.
- **Deliberately omitted:** No UI component library, no Tailwind, no Spring Security (for now).

## Hosting Constraints (Render Free)

- Single backend process: **0.1 CPU, 512 MB RAM**.
- Keep dependencies minimal, avoid heavy reflection/frameworks, keep startup fast, and bound thread pools, HTTP timeouts, and DB pool size appropriately.

## Dev Commands

```bash
# Database (from repo root; mapped to host port 5433 to avoid native Postgres on 5432)
docker compose up db

# Backend tests (from /backend; Windows: .\mvnw.cmd test)
./mvnw test

# Frontend dev server (from /frontend)
npm run dev
```

- **Backend tests must be run after touching the worker** (claiming, retries, backoff, timeouts, lease recovery, or fan-out isolation).

## Engineering Rules

- **SQL & timestamps:** All schema changes go through Flyway migrations. Store all timestamps as UTC (`TIMESTAMPTZ`) in Postgres; format them in a readable local/explicit format in the UI.
- **Secrets:** Never commit API keys, passwords, tokens, or real `.env` files. Use environment variables and provide safe defaults or `.env.example`.
- **Reliability:** Accept and persist incoming events before acknowledging. Never let one slow or failing destination block another.

## UI & Copy Rules

- Every button, filter, and control must do something real—no dead links or fake actions.
- No invented numbers, mock metrics, or placeholder charts in the UI.
- No emoji icons (use clean inline SVGs or crisp text labels).
- No purple gradients or generic glowing dashboard styling.
- No vague marketing copy (`supercharge`, `seamless`, `elevate`, etc.)—use plain, specific language, especially in errors and empty states.
