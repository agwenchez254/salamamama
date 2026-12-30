-- Append-only audit trail (FHIR AuditEvent-aligned). UPDATE/DELETE/TRUNCATE are rejected by trigger.
CREATE TABLE audit_event (
    id            uuid        PRIMARY KEY,
    occurred_at   timestamptz NOT NULL DEFAULT now(),
    actor_id      uuid,
    actor_username varchar(100),
    actor_roles   varchar(255),
    action        varchar(40)  NOT NULL,          -- READ, CREATE, UPDATE, CORRECT, LOGIN, LOGIN_FAILED, BREAK_GLASS, DENIED, ...
    resource_type varchar(60)  NOT NULL,
    resource_id   varchar(64),
    patient_id    uuid,                            -- subject of the access (for DSAR / access reports)
    outcome       varchar(20)  NOT NULL DEFAULT 'SUCCESS',
    reason        text,                            -- mandatory for break-glass and corrections
    source_ip     varchar(64),
    user_agent    varchar(255),
    before_state  text,                            -- metadata/diff summary for corrections (no raw PHI dumps)
    after_state   text,
    break_glass   boolean      NOT NULL DEFAULT false,
    correlation_id varchar(64)
);
CREATE INDEX audit_patient_idx ON audit_event (patient_id, occurred_at DESC);
CREATE INDEX audit_actor_idx ON audit_event (actor_id, occurred_at DESC);
CREATE INDEX audit_break_glass_idx ON audit_event (occurred_at DESC) WHERE break_glass;

CREATE FUNCTION audit_event_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_event is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER audit_event_no_update BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION audit_event_immutable();
CREATE TRIGGER audit_event_no_truncate BEFORE TRUNCATE ON audit_event
    FOR EACH STATEMENT EXECUTE FUNCTION audit_event_immutable();
