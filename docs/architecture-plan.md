# Keeper — Architecture Plan

Design blueprint for durable webhook ingestion, retry, fan-out, and outage recovery running on **Java 21, Spring Boot 3, Spring JDBC, PostgreSQL, Flyway** within a single Render free-tier process (**0.1 CPU, 512 MB RAM**).

---

## 1. Check on your three starting beliefs

All three are sound. Here are the subtle caveats to design around from day one:

1. **Commit to Postgres before returning `2xx`:** Right. Return `202 Accepted` only after the transaction commits. Keep the ingest transaction strictly DB-only (no outbound HTTP, no heavy parsing). *Caveat:* keep a separate small connection budget or short query timeouts so the delivery worker can never starve ingest connections on a small Postgres instance. Also consider deduplicating on `(source_id, external_event_id)` in case a provider retries *Keeper* after a timeout post-commit.
2. **Fan out into one `deliveries` row per destination at ingest time:** Right for a small store team (2–10 destinations). It gives atomic durability, independent retry clocks, and clean per-destination outage reports. *Caveat:* a brand-new destination added tomorrow won't automatically get old events (usually desirable), and at 1,000+ destinations per event you'd move fan-out off the ingest request path into an async fan-out job.
3. **Replay creates a new `deliveries` row instead of resetting the old one:** Right. It preserves an immutable audit trail of what failed and when. *Caveat:* link the new row via `replayed_from_delivery_id`, and make sure the UI/outage report clearly marks a failed delivery as **superseded / recovered** once its replay succeeds—otherwise Riya still sees red rows after fixing the outage.

---

## 2. SQL tables (PostgreSQL, all timestamps `TIMESTAMPTZ` UTC)

```sql
-- Incoming webhook providers (e.g., stripe, shopify, github)
CREATE TABLE sources (
    id                UUID PRIMARY KEY,
    slug              TEXT NOT NULL UNIQUE,   -- used in POST /ingest/{slug}
    name              TEXT NOT NULL,          -- "Stripe", "Shopify", "GitHub"
    signing_secret    TEXT,                   -- reserved for future HMAC verification
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Receiving apps / endpoints (real or built-in simulated targets)
CREATE TABLE destinations (
    id                UUID PRIMARY KEY,
    slug              TEXT NOT NULL UNIQUE,   -- e.g. "store-app", "analytics-app"
    name              TEXT NOT NULL,
    target_url        TEXT NOT NULL,
    kind              TEXT NOT NULL,          -- 'simulated' | 'http'
    max_attempts      INT NOT NULL DEFAULT 6,
    timeout_ms        INT NOT NULL DEFAULT 5000,
    max_in_flight     INT NOT NULL DEFAULT 2, -- per-destination concurrency cap
    is_paused         BOOLEAN NOT NULL DEFAULT FALSE,
    -- Built-in simulator controls (only used when kind = 'simulated')
    sim_mode          TEXT NOT NULL DEFAULT 'healthy', -- 'healthy' | 'fail' | 'slow'
    sim_status_code   INT NOT NULL DEFAULT 500,
    sim_delay_ms      INT NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Routing rules: which source sends to which destination
CREATE TABLE subscriptions (
    id                UUID PRIMARY KEY,
    source_id         UUID NOT NULL REFERENCES sources(id),
    destination_id    UUID NOT NULL REFERENCES destinations(id),
    event_type_filter TEXT,                   -- NULL = all events (optional)
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (source_id, destination_id)
);

-- Immutable raw webhook payload accepted at ingest
CREATE TABLE events (
    id                UUID PRIMARY KEY,
    source_id         UUID NOT NULL REFERENCES sources(id),
    external_event_id TEXT,                   -- provider ID (evt_..., X-GitHub-Delivery, etc.)
    event_type        TEXT NOT NULL,          -- e.g. "payment_intent.succeeded"
    summary_ref       TEXT,                   -- extracted key like order #1042 or customer email for outage report
    headers_json      JSONB NOT NULL,
    payload_raw       TEXT NOT NULL,          -- exact raw bytes/string as received
    payload_json      JSONB,                  -- parsed copy for display/search (nullable if invalid JSON)
    received_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_events_source_external_id
    ON events (source_id, external_event_id)
    WHERE external_event_id IS NOT NULL;

CREATE INDEX idx_events_received_at ON events (received_at DESC);

-- One row per (event, destination) — plus new rows created by replay
CREATE TABLE deliveries (
    id                       UUID PRIMARY KEY,
    event_id                 UUID NOT NULL REFERENCES events(id),
    destination_id           UUID NOT NULL REFERENCES destinations(id),
    replayed_from_delivery_id UUID REFERENCES deliveries(id),
    status                   TEXT NOT NULL,   -- 'pending' | 'in_flight' | 'retrying' | 'succeeded' | 'failed'
    attempt_count            INT NOT NULL DEFAULT 0,
    max_attempts             INT NOT NULL,
    next_attempt_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- Lease fields for safe concurrent claiming & crash recovery
    locked_by                TEXT,            -- worker instance ID
    locked_at                TIMESTAMPTZ,
    lease_expires_at         TIMESTAMPTZ,
    lease_token              UUID,            -- fencing token checked on write-back
    -- Last outcome summary (denormalized for fast list/outage queries)
    last_http_status         INT,
    last_error               TEXT,
    last_duration_ms         INT,
    last_attempted_at        TIMESTAMPTZ,
    completed_at             TIMESTAMPTZ,
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Hot index for worker claiming
CREATE INDEX idx_deliveries_claim
    ON deliveries (next_attempt_at, destination_id)
    WHERE status IN ('pending', 'retrying');

-- Hot index for lease reaper
CREATE INDEX idx_deliveries_expired_lease
    ON deliveries (lease_expires_at)
    WHERE status = 'in_flight';

-- Hot index for outage report (destination + time window)
CREATE INDEX idx_deliveries_outage_report
    ON deliveries (destination_id, created_at DESC, status);

CREATE INDEX idx_deliveries_event_id ON deliveries (event_id);

-- Append-only history of every HTTP attempt
CREATE TABLE delivery_attempts (
    id                UUID PRIMARY KEY,
    delivery_id       UUID NOT NULL REFERENCES deliveries(id),
    attempt_number    INT NOT NULL,
    started_at        TIMESTAMPTZ NOT NULL,
    finished_at       TIMESTAMPTZ NOT NULL,
    duration_ms       INT NOT NULL,
    http_status       INT,                    -- NULL on DNS/connect/timeout error
    response_snippet  TEXT,                   -- truncated (e.g. max 2 KB)
    error_message     TEXT,
    outcome           TEXT NOT NULL           -- 'succeeded' | 'failed' | 'timeout' | 'recovered_from_lease'
);

CREATE INDEX idx_delivery_attempts_delivery
    ON delivery_attempts (delivery_id, attempt_number);
```

*Note on `replayed_from_delivery_id`:* To answer "was this failed delivery later recovered?", query whether any child row referencing `d.id` has `status = 'succeeded'` (or index `replayed_from_delivery_id WHERE replayed_from_delivery_id IS NOT NULL`).

---

## 3. Delivery state machine

```mermaid
stateDiagram-v2
    [*] --> pending : ingest or replay creates row
    pending --> in_flight : worker claims (sets lease_token + lease_expires_at)
    retrying --> in_flight : worker claims after next_attempt_at
    in_flight --> succeeded : HTTP 2xx received
    in_flight --> retrying : non-2xx / timeout / error AND attempt_count < max_attempts
    in_flight --> failed : non-2xx / timeout / error AND attempt_count >= max_attempts
    in_flight --> retrying : lease expired (crash reaper) AND attempt_count < max_attempts
    in_flight --> failed : lease expired (crash reaper) AND attempt_count >= max_attempts
    succeeded --> [*]
    failed --> [*] : terminal (never mutated; replay inserts a NEW pending row)
```

Rules:
- `succeeded` and `failed` are **terminal**.
- **Replay** never flips a `failed` row back to `pending`. It inserts a new `pending` row with `replayed_from_delivery_id = old.id`, `attempt_count = 0`, `next_attempt_at = now()`.
- Every state transition **out** of `in_flight` must include `AND lease_token = :token` in its `WHERE` clause so a stalled old worker cannot overwrite a newer worker's result.

---

## 4. Claiming deliveries so two workers can't send it twice

Even though Render runs a single process today, the claim query uses PostgreSQL row-level locking with **`FOR UPDATE SKIP LOCKED`** plus a **lease fencing token**:

1. In a **short** transaction (never held during the HTTP call):
   - Select eligible rows where `status IN ('pending', 'retrying')`, `next_attempt_at <= now()`, and the destination is not paused.
   - Filter out destinations that already have `>= dest.max_in_flight` rows in `status = 'in_flight'` with an unexpired lease.
   - Use `ORDER BY next_attempt_at ASC LIMIT :batch_size FOR UPDATE SKIP LOCKED`.
   - Immediately update those rows to:
     - `status = 'in_flight'`
     - `attempt_count = attempt_count + 1`
     - `locked_by = :worker_id`
     - `locked_at = now()`
     - `lease_expires_at = now() + :lease_duration` (e.g., `timeout_ms + 15s`, minimum `30s`)
     - `lease_token = gen_random_uuid()`
   - Commit and release the DB connection immediately.
2. Perform the outbound HTTP call **outside** any DB transaction.
3. Open a second short transaction to insert into `delivery_attempts` and update `deliveries` **only if** `id = :id AND status = 'in_flight' AND lease_token = :lease_token`. If 0 rows are updated, the lease had already been reaped—log it and discard the stale update.

With two (or ten) worker instances, `SKIP LOCKED` ensures they pick disjoint rows without blocking each other.

---

## 5. What happens if the process dies mid-HTTP-call?

A delivery row is left with `status = 'in_flight'` and a `lease_expires_at` in the future.

- **On startup and periodically (every ~15–30s)**, a lightweight **lease reaper** runs:
  - Finds rows with `status = 'in_flight' AND lease_expires_at < now()`.
  - Clears `locked_by`, `locked_at`, `lease_expires_at`, `lease_token`.
  - Records a `delivery_attempts` row with `outcome = 'recovered_from_lease'` so the timeline explains *why* there was a gap.
  - Moves the row to `retrying` (if `attempt_count < max_attempts`, with backoff) or `failed` (if exhausted).
- **Can a destination receive the same event twice?** **Yes.** If the receiver processed the request and sent `200 OK`, and our process crashed *before* committing the outcome to Postgres, the reaper will re-queue it. That is fundamental **at-least-once delivery** in HTTP webhooks. Receiving apps must deduplicate using a stable ID header we send (e.g., `X-Keeper-Event-Id` and the provider's original `external_event_id`).

---

## 6. Retry & backoff schedule

Exponential backoff with bounded jitter, calculated when moving `in_flight` → `retrying`:

- Formula: `delay = min(base_delay * 2^(attempt - 1), max_delay) + random(0, jitter)`
- Two sensible modes via environment variables (so the reviewer demo doesn't wait 3 hours, while production behavior is realistic):
  - **Demo/default profile** (recommended for take-home evaluation): `base = 5s`, `max = 120s`, `max_attempts = 5`, jitter `0–20%` → attempts roughly at `0s, 5s, 10s, 20s, 40s` (exhausts in ~75–90s so someone testing can watch auto-retry *and* exhaustion live).
  - **Production profile** (configurable via env): `base = 30s`, `max = 3600s`, `max_attempts = 8` (covers short outages up to hours without hammering a down server).
- **What counts as retryable:** Any non-`2xx` status, timeout, connection refusal, or DNS error. *(See Open Question #2 below on `4xx` handling.)*

---

## 7. Preventing one slow destination from starving the others

Three layers, all cheap on 0.1 CPU / 512 MB RAM:

1. **Strict HTTP timeouts:** Every destination has a bounded `connect_timeout` (e.g., `2s`) and `read_timeout` (`timeout_ms`, default `5s`, capped e.g. `10s`). A hanging app releases its worker slot quickly.
2. **Per-destination in-flight cap in the claim query:** Using a `ROW_NUMBER() OVER (PARTITION BY destination_id ORDER BY next_attempt_at)` in a CTE, combined with the count of currently unexpired `in_flight` rows for each destination, we only claim up to `dest.max_in_flight` (e.g., `2`) deliveries per destination at once. If global worker concurrency is `6`–`8`, one slow app can occupy at most `2` slots—the remaining `4`–`6` slots continue delivering immediately to healthy apps.
3. **Bounded worker pool & memory:** Fixed small `ExecutorService` (or Java 21 virtual threads with a hard `Semaphore` cap so we don't blow memory or Postgres connections) plus strict response body truncation (`max 2 KB` stored in `delivery_attempts.response_snippet`).

*(Optional later improvement: per-destination circuit breaker / cooldown—if a destination fails N times in a row, pause claiming it for 30s–60s so we don't even burn those 2 slots repeatedly.)*

---

## 8. What breaks first at 100x traffic

At ~100x (e.g., 1,000+ events/sec instead of 10/sec):

1. **Single Render free-tier worker (0.1 CPU, 512 MB RAM):** Outbound HTTP + JSON parsing + DB polling saturates CPU and memory first.
   - *Fix:* Split ingest API and delivery worker into separate services, scale worker horizontally (`SKIP LOCKED` already supports multiple instances).
2. **Postgres write/index pressure on `deliveries` and `delivery_attempts`:** Every delivery attempt causes multiple updates + index maintenance, and the `FOR UPDATE SKIP LOCKED` CTE with `COUNT(*) ... GROUP BY destination_id` gets more expensive as the table grows.
   - *Fix:* Partition `events`, `deliveries`, and `delivery_attempts` by time (daily/weekly); archive or TTL old `delivery_attempts`; tune autovacuum aggressively on `deliveries` due to hot status updates.
3. **Synchronous fan-out during ingest:** If each event fans out to many destinations inside the `POST /ingest` transaction, ingest p99 latency climbs.
   - *Fix:* Move fan-out to an async step or queue (Postgres + `LISTEN/NOTIFY`, SQS, or Kafka/Redpanda once justified).
4. **DB connection pool saturation:** Multiple workers competing with ingest for limited Postgres connections.
   - *Fix:* Add PgBouncer in transaction pooling mode and separate ingest vs. worker pool limits.
5. **Thundering herd after an outage recovers:** Hundreds of retried deliveries all become due at once and hit the recovering app.
   - *Fix:* Rate-limit deliveries per destination (token bucket) and spread bulk replays with staggered `next_attempt_at`.

---

## 9. Decisions

1. **Targets:** Built-in simulated apps are the default and work with zero setup. Real `https://` URLs are allowed only when `KEEPER_ALLOW_REAL_TARGETS=true`. When enabled, block localhost and private IP ranges (`127.0.0.0/8`, `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`, `169.254.0.0/16`, `::1`, `fc00::/7`) and disallow redirects to private ranges. When off, the API rejects real URLs and the UI explains why.
2. **`4xx` retry policy:** Fail immediately on `4xx` except `408` and `429`. For `429`, if `Retry-After` is present and `<= 1 hour`, use it (capped at max delay); otherwise use normal backoff. `5xx`, timeouts, connect errors, and DNS errors retry.
3. **Default backoff profile:** Fast demo defaults via env vars: base `5s`, max `120s`, max `5` attempts, `0–20%` jitter (prod can override to `30s` / `3600s` / `8`). Store the current computed delay on retrying deliveries so the UI can show `"next try in Xs"`.
4. **Outage report default filter:** Shows `failed` + `retrying` rows not yet recovered by a later succeeded replay. Add a **"show recovered"** toggle that includes failed rows whose replay succeeded, styled calmly (muted/green, not red).
5. **`summary_ref` extraction & invalid JSON:** First hit in order—Stripe: `data.object.id`, then `receipt_email`; Shopify: `order_number`, then `email`; GitHub: `repository.full_name` + short commit SHA. Unknown shape → `null` (never fail ingest). Invalid JSON → keep raw payload; `event_type` from `X-Keeper-Event-Type` header or `"unknown"`.
