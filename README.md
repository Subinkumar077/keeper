# Keeper

Keeper is a webhook ingestion, retry, fan-out, and outage recovery tool for a small online store team. It persists incoming webhooks from services like Stripe, Shopify, and GitHub before acknowledging them, retries failed deliveries independently per destination with backoff, and helps engineers see what was affected and replay missed events safely after an outage.

Local Docker Postgres maps host port `5433` to container port `5432` (`5433:5432`) so it does not collide with a native PostgreSQL service listening on `5432`. In Docker/Render deployments, the port is unaffected and configured via `DATABASE_URL` and `PORT`.
