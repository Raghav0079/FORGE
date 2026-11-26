CREATE TABLE IF NOT EXISTS security_events (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type     VARCHAR(64)  NOT NULL,
    actor          VARCHAR(255) NOT NULL,
    source_ip      VARCHAR(64)  NOT NULL DEFAULT '',
    resource       VARCHAR(512) NOT NULL DEFAULT '',
    details        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    severity       VARCHAR(16)  NOT NULL,
    is_alert       BOOLEAN      NOT NULL DEFAULT FALSE,
    alert_reasons  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_security_events_alert_created
    ON security_events (is_alert, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_security_events_actor_created
    ON security_events (actor, created_at DESC);

CREATE TABLE IF NOT EXISTS audit_logs (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id    UUID         NOT NULL REFERENCES security_events(id) ON DELETE CASCADE,
    action      VARCHAR(128) NOT NULL,
    actor       VARCHAR(255) NOT NULL,
    details     JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_created
    ON audit_logs (created_at DESC);
