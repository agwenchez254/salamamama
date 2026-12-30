CREATE SEQUENCE mrn_seq START 100000;

CREATE TABLE patient (
    id                uuid PRIMARY KEY,
    mrn               varchar(20) NOT NULL UNIQUE,
    given_name        varchar(100) NOT NULL,
    family_name       varchar(100) NOT NULL,
    birth_date        date NOT NULL,
    sex               varchar(10) NOT NULL,
    phone_enc         text,                      -- AES-256-GCM
    national_id_enc   text,                      -- AES-256-GCM
    national_id_hash  varchar(64) UNIQUE,        -- HMAC blind index for duplicate detection / exact lookup
    address_enc       text,
    facility_id       uuid NOT NULL,
    mother_patient_id uuid REFERENCES patient (id),   -- set for newborns
    deceased          boolean NOT NULL DEFAULT false,
    created_by        uuid,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0
);
CREATE INDEX patient_name_idx ON patient (lower(family_name), lower(given_name));
CREATE INDEX patient_facility_idx ON patient (facility_id);

-- Kenya DPA 2019: lawful basis + explicit consent per purpose / third-party recipient.
CREATE TABLE patient_consent (
    id           uuid PRIMARY KEY,
    patient_id   uuid NOT NULL REFERENCES patient (id),
    purpose      varchar(40) NOT NULL,       -- TREATMENT, HIE_SHARING, RESEARCH, BILLING_PAYER, SMS_REMINDERS
    lawful_basis varchar(40) NOT NULL,       -- CONSENT, VITAL_INTERESTS, LEGAL_OBLIGATION, CONTRACT
    recipient    varchar(120),               -- third party (e.g. SHA, DHA exchange)
    granted      boolean NOT NULL,
    granted_at   timestamptz NOT NULL DEFAULT now(),
    withdrawn_at timestamptz,
    recorded_by  uuid
);
CREATE INDEX consent_lookup_idx ON patient_consent (patient_id, purpose);

CREATE TABLE dsar_request (
    id           uuid PRIMARY KEY,
    patient_id   uuid NOT NULL REFERENCES patient (id),
    type         varchar(30) NOT NULL,       -- ACCESS, RECTIFICATION, RESTRICTION, OBJECTION, ERASURE_REVIEW
    status       varchar(20) NOT NULL DEFAULT 'OPEN',
    details      text,
    requested_at timestamptz NOT NULL DEFAULT now(),
    due_at       timestamptz NOT NULL,       -- statutory response window (configurable)
    completed_at timestamptz,
    handled_by   uuid,
    outcome_note text
);

CREATE TABLE ward (
    id          uuid PRIMARY KEY,
    facility_id uuid NOT NULL,
    code        varchar(20) NOT NULL,
    name        varchar(120) NOT NULL,
    type        varchar(20) NOT NULL,        -- ANC_CLINIC, PNC_CLINIC, MATERNITY, OPD, EMERGENCY
    UNIQUE (facility_id, code)
);
CREATE TABLE bed (
    id      uuid PRIMARY KEY,
    ward_id uuid NOT NULL REFERENCES ward (id),
    label   varchar(20) NOT NULL,
    UNIQUE (ward_id, label)
);

CREATE TABLE encounter (
    id              uuid PRIMARY KEY,
    patient_id      uuid NOT NULL REFERENCES patient (id),
    facility_id     uuid NOT NULL,
    class           varchar(20) NOT NULL,    -- OPD, IPD, EMERGENCY
    status          varchar(20) NOT NULL,    -- ARRIVED, TRIAGED, IN_PROGRESS, FINISHED, CANCELLED
    ward_id         uuid REFERENCES ward (id),
    bed_id          uuid REFERENCES bed (id),
    priority        smallint NOT NULL DEFAULT 3 CHECK (priority BETWEEN 1 AND 5),  -- 1 = resuscitation
    chief_complaint varchar(500),
    practitioner_id uuid,
    started_at      timestamptz NOT NULL DEFAULT now(),
    ended_at        timestamptz,
    version         bigint NOT NULL DEFAULT 0
);
CREATE INDEX encounter_queue_idx ON encounter (ward_id, status, priority, started_at);
CREATE INDEX encounter_patient_idx ON encounter (patient_id, started_at DESC);
-- A bed can hold at most one active admission.
CREATE UNIQUE INDEX encounter_bed_active_uq ON encounter (bed_id)
    WHERE bed_id IS NOT NULL AND status IN ('ARRIVED','TRIAGED','IN_PROGRESS');
