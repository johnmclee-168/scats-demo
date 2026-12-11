-- Operator acknowledgement of alerts and readable note authors (web UI quick wins).
-- An acknowledgement records who saw the alert and when, with an optional comment; the first
-- acknowledgement wins (the write is idempotent) and is audited in audit_log. It does not close the
-- alert: alerts close when the condition clears (status processor).
ALTER TABLE alert
    ADD COLUMN acknowledged_at     timestamptz,
    ADD COLUMN acknowledged_by     text,
    ADD COLUMN acknowledged_by_sub text,
    ADD COLUMN ack_comment         text CHECK (char_length(ack_comment) <= 500);

-- Display name of the note author (token preferred_username / username); author_sub stays the
-- identity of record. NULL for notes written before this migration.
ALTER TABLE site_note ADD COLUMN author_name text;
