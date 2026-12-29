# Keeper architecture

## Event path

```
provider POST /api/ingest/{source}
  -> token check (constant time)
  -> raw body stored (max 512 KB)
  -> one transaction: insert event + one pending delivery per subscription
  -> 202 {eventId, deliveries}
worker (every 1s):
  -> claim due deliveries with FOR UPDATE SKIP LOCKED
  -> send HTTP outside the transaction
  -> record attempt, update delivery status
```

## Data model

sources, destinations, subscriptions, events, deliveries, delivery_attempts.
See docs/architecture-plan.md for the full schema.

## Crash mid-delivery

A delivery stays in_flight with a lease. A reaper finds expired leases, records
a recovered_from_lease attempt, and moves the row to retrying or failed. The
receiver can see the same event twice. Receiving apps dedupe on X-Keeper-Event-Id.

## Retry

Backoff 5s base, 120s max, 5 attempts, 0-20% jitter. 4xx fails fast except 408
and 429. Timeouts and 5xx retry.

## Slow app isolation

Strict HTTP timeouts, per-destination in-flight cap of 2, bounded worker pool.
One slow destination cannot take the whole pool.

## What breaks at 100x

Single process CPU, Postgres write pressure, synchronous fan-out, connection
pool saturation. Fix by scaling workers, partitioning tables, and moving fan-out
off the request path.
