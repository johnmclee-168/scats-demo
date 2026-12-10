-- Operational schema for John Lee SCATS Demo (docs/data-model.md). Owned by site-api (Flyway);
-- status-processor writes to site_status, detector_count, alert, region and processed_event.

CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE region (
    region_id          text PRIMARY KEY,
    name               text        NOT NULL,
    link_state         text        NOT NULL DEFAULT 'UP' CHECK (link_state IN ('UP', 'LINK_LOST')),
    last_heartbeat_at  timestamptz,
    created_at         timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE site (
    site_id         text PRIMARY KEY,
    region_id       text        NOT NULL REFERENCES region (region_id) ON DELETE CASCADE,
    name            text        NOT NULL,
    geom            geometry(Point, 4326) NOT NULL,
    lga             text,
    lga_checked_at  timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint      NOT NULL DEFAULT 0
);
CREATE INDEX site_geom_gist ON site USING gist (geom);
CREATE INDEX site_region_idx ON site (region_id);
CREATE INDEX site_lga_retry_idx ON site (lga_checked_at) WHERE lga IS NULL;

CREATE TABLE approach (
    approach_id  text PRIMARY KEY,
    site_id      text NOT NULL REFERENCES site (site_id) ON DELETE CASCADE,
    direction    text NOT NULL CHECK (direction IN ('N', 'S', 'E', 'W'))
);
CREATE INDEX approach_site_idx ON approach (site_id);

CREATE TABLE detector (
    detector_id   text PRIMARY KEY,
    approach_id   text        NOT NULL REFERENCES approach (approach_id) ON DELETE CASCADE,
    is_strategic  boolean     NOT NULL,
    installed_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX detector_approach_idx ON detector (approach_id);

-- Hot counts (last 48 h), range-partitioned by day; old partitions are dropped, not deleted.
CREATE TABLE detector_count (
    detector_id       text         NOT NULL REFERENCES detector (detector_id) ON DELETE CASCADE,
    interval_start    timestamptz  NOT NULL,
    interval_seconds  int          NOT NULL CHECK (interval_seconds IN (60, 900)),
    volume            int          NOT NULL CHECK (volume >= 0),
    occupancy_pct     numeric(5,2) NOT NULL CHECK (occupancy_pct BETWEEN 0 AND 100),
    ds                numeric(5,3),
    quality_flag      text         NOT NULL DEFAULT 'OK' CHECK (quality_flag IN ('OK', 'STUCK', 'DEAD', 'SUSPECT')),
    samples           int          NOT NULL DEFAULT 1,
    PRIMARY KEY (detector_id, interval_seconds, interval_start)
) PARTITION BY RANGE (interval_start);

-- Safety net for rows outside the managed daily partitions (should stay empty).
CREATE TABLE detector_count_default PARTITION OF detector_count DEFAULT;

-- Creates daily partitions from yesterday to two days ahead and drops partitions older than the
-- retention. Called by the migration and hourly by site-api (PartitionMaintenance).
CREATE OR REPLACE FUNCTION maintain_detector_count_partitions(retention_days int DEFAULT 2)
RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    d date;
    part record;
BEGIN
    FOR d IN SELECT generate_series(current_date - 1, current_date + 2, interval '1 day')::date LOOP
        EXECUTE format(
            'CREATE TABLE IF NOT EXISTS %I PARTITION OF detector_count FOR VALUES FROM (%L) TO (%L)',
            'detector_count_' || to_char(d, 'YYYYMMDD'), d::timestamptz, (d + 1)::timestamptz);
    END LOOP;
    FOR part IN
        SELECT c.relname FROM pg_inherits i
        JOIN pg_class c ON c.oid = i.inhrelid
        JOIN pg_class p ON p.oid = i.inhparent
        WHERE p.relname = 'detector_count' AND c.relname ~ '^detector_count_[0-9]{8}$'
          AND to_date(substring(c.relname from 16), 'YYYYMMDD') < current_date - retention_days
    LOOP
        EXECUTE format('DROP TABLE IF EXISTS %I', part.relname);
    END LOOP;
END $$;

SELECT maintain_detector_count_partitions();

CREATE TABLE site_status (
    site_id           text PRIMARY KEY REFERENCES site (site_id) ON DELETE CASCADE,
    mode              text        NOT NULL CHECK (mode IN ('MASTERLINK', 'FLEXILINK', 'ISOLATED', 'FLASH')),
    mode_since        timestamptz NOT NULL,
    last_event_time   timestamptz NOT NULL,
    last_heartbeat_at timestamptz,
    faulty_detectors  int         NOT NULL DEFAULT 0,
    green_ratio       numeric(4,3),
    version           bigint      NOT NULL DEFAULT 0
);

CREATE TABLE alert (
    alert_id   uuid PRIMARY KEY,
    site_id    text        NOT NULL REFERENCES site (site_id) ON DELETE CASCADE,
    type       text        NOT NULL CHECK (type IN ('LINK_LOST', 'DETECTOR_STUCK', 'DETECTOR_DEAD', 'MODE_CHANGE')),
    severity   text        NOT NULL CHECK (severity IN ('INFO', 'WARN', 'CRITICAL')),
    detail     text,
    opened_at  timestamptz NOT NULL,
    closed_at  timestamptz
);
CREATE INDEX alert_open_site_idx ON alert (site_id) WHERE closed_at IS NULL;
-- Only one open alert of each type per site (and per detector for detector alerts, via detail).
CREATE UNIQUE INDEX alert_one_open_uq ON alert (site_id, type, coalesce(detail, '')) WHERE closed_at IS NULL;

CREATE TABLE site_note (
    note_id          uuid PRIMARY KEY,
    site_id          text        NOT NULL REFERENCES site (site_id) ON DELETE CASCADE,
    idempotency_key  text        NOT NULL UNIQUE,
    author_sub       text        NOT NULL,
    text             text        NOT NULL CHECK (char_length(text) BETWEEN 1 AND 2000),
    created_at       timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX site_note_site_idx ON site_note (site_id, created_at DESC);

-- Audit trail for user writes (notes, site changes).
CREATE TABLE audit_log (
    audit_id    bigserial PRIMARY KEY,
    actor_sub   text        NOT NULL,
    action      text        NOT NULL,
    target      text        NOT NULL,
    detail      jsonb,
    at          timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_target_idx ON audit_log (target, at DESC);

CREATE TABLE processed_event (
    event_id      uuid PRIMARY KEY,
    processed_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX processed_event_at_idx ON processed_event (processed_at);
