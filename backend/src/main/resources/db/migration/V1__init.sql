-- V1: Core Keeper schema (all timestamps UTC TIMESTAMPTZ)

CREATE TABLE sources (
    id                UUID PRIMARY KEY,
    slug              TEXT NOT NULL UNIQUE,
    name              TEXT NOT NULL,
    ingest_token      TEXT NOT NULL,
    signing_secret    TEXT,
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE destinations (
    id                UUID PRIMARY KEY,
    slug              TEXT NOT NULL UNIQUE,
    name              TEXT NOT NULL,
    target_url        TEXT NOT NULL,
    kind              TEXT NOT NULL,                  -- 'simulated' | 'http'
    signing_secret    TEXT,
    max_attempts      INT NOT NULL DEFAULT 5,
    connect_timeout_ms INT NOT NULL DEFAULT 2000,
    timeout_ms        INT NOT NULL DEFAULT 5000,
    max_in_flight     INT NOT NULL DEFAULT 2,
    is_paused         BOOLEAN NOT NULL DEFAULT FALSE,
    sim_mode          TEXT NOT NULL DEFAULT 'healthy', -- 'healthy' | 'fail' | 'slow'
    sim_status_code   INT NOT NULL DEFAULT 500,
    sim_delay_ms      INT NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE subscriptions (
    id                UUID PRIMARY KEY,
    source_id         UUID NOT NULL REFERENCES sources(id),
    destination_id    UUID NOT NULL REFERENCES destinations(id),
    event_type_filter TEXT,
    is_active         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (source_id, destination_id)
);

CREATE TABLE events (
    id                UUID PRIMARY KEY,
    source_id         UUID NOT NULL REFERENCES sources(id),
    external_event_id TEXT,
    event_type        TEXT NOT NULL,
    summary_ref       TEXT,
    headers_json      JSONB NOT NULL,
    payload_raw       TEXT NOT NULL,
    payload_json      JSONB,
    received_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_events_source_external_id
    ON events (source_id, external_event_id)
    WHERE external_event_id IS NOT NULL;

CREATE INDEX idx_events_received_at
    ON events (received_at DESC);

CREATE TABLE deliveries (
    id                        UUID PRIMARY KEY,
    event_id                  UUID NOT NULL REFERENCES events(id),
    destination_id            UUID NOT NULL REFERENCES destinations(id),
    replayed_from_delivery_id UUID REFERENCES deliveries(id),
    status                    TEXT NOT NULL,          -- 'pending' | 'in_flight' | 'retrying' | 'succeeded' | 'failed'
    attempt_count             INT NOT NULL DEFAULT 0,
    max_attempts              INT NOT NULL,
    next_attempt_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    locked_by                 TEXT,
    locked_at                 TIMESTAMPTZ,
    lease_expires_at          TIMESTAMPTZ,
    lease_token               UUID,
    last_http_status          INT,
    last_error                TEXT,
    last_duration_ms          INT,
    last_attempted_at         TIMESTAMPTZ,
    completed_at              TIMESTAMPTZ,
    created_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_deliveries_claim
    ON deliveries (next_attempt_at, destination_id)
    WHERE status IN ('pending', 'retrying');

CREATE INDEX idx_deliveries_expired_lease
    ON deliveries (lease_expires_at)
    WHERE status = 'in_flight';

CREATE INDEX idx_deliveries_outage_report
    ON deliveries (destination_id, created_at DESC, status);

CREATE INDEX idx_deliveries_event_id
    ON deliveries (event_id);

CREATE INDEX idx_deliveries_replayed_from
    ON deliveries (replayed_from_delivery_id)
    WHERE replayed_from_delivery_id IS NOT NULL;

CREATE TABLE delivery_attempts (
    id                UUID PRIMARY KEY,
    delivery_id       UUID NOT NULL REFERENCES deliveries(id),
    attempt_number    INT NOT NULL,
    started_at        TIMESTAMPTZ NOT NULL,
    finished_at       TIMESTAMPTZ NOT NULL,
    duration_ms       INT NOT NULL,
    http_status       INT,
    response_snippet  TEXT,
    error_message     TEXT,
    outcome           TEXT NOT NULL                   -- 'succeeded' | 'failed' | 'timeout' | 'recovered_from_lease'
);

CREATE INDEX idx_delivery_attempts_delivery
    ON delivery_attempts (delivery_id, attempt_number);
