-- Append-only audit log (FR-LOG-01). Rows can be added, never changed or removed.
CREATE TABLE audit_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    actor_subject VARCHAR(64),             -- null for system jobs
    actor_name    VARCHAR(255),
    action        VARCHAR(32)  NOT NULL,
    entity        VARCHAR(64)  NOT NULL,
    entity_id     VARCHAR(64)  NOT NULL,
    before        JSONB,
    after         JSONB,
    ip            VARCHAR(45)
);

CREATE INDEX audit_log_entity_idx ON audit_log (entity, entity_id, at DESC);
CREATE INDEX audit_log_actor_idx  ON audit_log (actor_subject, at DESC);
CREATE INDEX audit_log_at_idx     ON audit_log (at DESC);

CREATE FUNCTION audit_log_reject_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only';
END;
$$;

CREATE TRIGGER audit_log_no_update_delete BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION audit_log_reject_change();
CREATE TRIGGER audit_log_no_truncate BEFORE TRUNCATE ON audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION audit_log_reject_change();
