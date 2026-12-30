CREATE TABLE facility (
    id   uuid PRIMARY KEY,
    code varchar(20) NOT NULL UNIQUE,   -- e.g. MFL code in Kenya
    name varchar(200) NOT NULL
);

CREATE TABLE app_user (
    id              uuid PRIMARY KEY,
    username        varchar(100) NOT NULL UNIQUE,
    password_hash   varchar(100) NOT NULL,
    full_name       varchar(200) NOT NULL,
    email           varchar(200),
    facility_id     uuid REFERENCES facility (id),
    patient_id      uuid,                       -- set for PATIENT_MOTHER portal accounts (no FK across modules)
    enabled         boolean NOT NULL DEFAULT true,
    failed_attempts integer NOT NULL DEFAULT 0,
    locked_until    timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0
);

CREATE TABLE user_role (
    user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    role    varchar(30) NOT NULL,
    PRIMARY KEY (user_id, role)
);

CREATE TABLE refresh_token (
    id         uuid PRIMARY KEY,
    user_id    uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash varchar(64) NOT NULL UNIQUE,     -- SHA-256 hex; raw token is never stored
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE break_glass_grant (
    id            uuid PRIMARY KEY,
    user_id       uuid NOT NULL REFERENCES app_user (id),
    patient_id    uuid NOT NULL,
    justification text NOT NULL CHECK (length(justification) >= 20),
    granted_at    timestamptz NOT NULL DEFAULT now(),
    expires_at    timestamptz NOT NULL,
    revoked_at    timestamptz,
    reviewed_by   uuid,                          -- post-hoc privacy officer review
    reviewed_at   timestamptz
);
CREATE INDEX break_glass_active_idx ON break_glass_grant (user_id, patient_id, expires_at);
