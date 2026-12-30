CREATE TABLE pregnancy_episode (
    id          uuid PRIMARY KEY,
    patient_id  uuid NOT NULL,
    facility_id uuid NOT NULL,
    lmp         date,
    edd         date NOT NULL,
    edd_method  varchar(20) NOT NULL,        -- LMP_NAEGELE, ULTRASOUND
    gravida     smallint NOT NULL CHECK (gravida >= 1),
    parity      smallint NOT NULL CHECK (parity >= 0),
    abortions   smallint NOT NULL DEFAULT 0,
    status      varchar(20) NOT NULL,        -- ACTIVE, DELIVERED, TERMINATED, CLOSED
    created_by  uuid,
    created_at  timestamptz NOT NULL DEFAULT now(),
    closed_at   timestamptz,
    version     bigint NOT NULL DEFAULT 0
);
-- one active pregnancy per patient
CREATE UNIQUE INDEX pregnancy_one_active_uq ON pregnancy_episode (patient_id) WHERE status = 'ACTIVE';

CREATE TABLE pregnancy_risk_flag (
    episode_id uuid NOT NULL REFERENCES pregnancy_episode (id) ON DELETE CASCADE,
    flag       varchar(40) NOT NULL,
    PRIMARY KEY (episode_id, flag)
);

CREATE TABLE anc_visit (
    id               uuid PRIMARY KEY,
    episode_id       uuid NOT NULL REFERENCES pregnancy_episode (id),
    visit_number     smallint NOT NULL,
    scheduled_date   date NOT NULL,
    performed_at     timestamptz,
    status           varchar(20) NOT NULL,   -- SCHEDULED, COMPLETED, MISSED, CANCELLED
    gestational_days integer,
    fundal_height_cm numeric(4,1),
    fetal_heart_rate smallint,
    fetal_movement   varchar(20),            -- NORMAL, REDUCED, ABSENT, NOT_YET_FELT
    presentation     varchar(20),
    notes            text,
    performed_by     uuid,
    version          bigint NOT NULL DEFAULT 0,
    UNIQUE (episode_id, visit_number)
);

-- Generic coded observation (FHIR Observation). Rows are immutable except status transitions;
-- corrections create a new row pointing at the one it supersedes (addendum semantics).
CREATE TABLE clinical_observation (
    id              uuid PRIMARY KEY,
    patient_id      uuid NOT NULL,
    episode_id      uuid REFERENCES pregnancy_episode (id),
    encounter_id    uuid,
    category        varchar(30) NOT NULL,    -- vital-signs, laboratory, exam, survey, imaging
    code_system     varchar(120) NOT NULL,
    code_version    varchar(30),
    code            varchar(40) NOT NULL,
    code_display    varchar(200),
    value_numeric   numeric(14,4),
    value_unit      varchar(30),             -- UCUM
    value_text      varchar(500),
    effective_at    timestamptz NOT NULL,    -- clinically relevant time
    issued_at       timestamptz NOT NULL DEFAULT now(),   -- when it reached the system (late-arriving results)
    late_arrival    boolean NOT NULL DEFAULT false,
    status          varchar(20) NOT NULL,    -- FINAL, AMENDED, ENTERED_IN_ERROR
    supersedes_id   uuid REFERENCES clinical_observation (id),
    correction_reason text,
    source          varchar(20) NOT NULL,    -- MANUAL, DEVICE, LAB_INTERFACE
    source_detail   varchar(120),
    recorded_by     uuid NOT NULL,
    CHECK (value_numeric IS NOT NULL OR value_text IS NOT NULL)
);
CREATE INDEX obs_patient_idx ON clinical_observation (patient_id, effective_at DESC);
CREATE INDEX obs_episode_idx ON clinical_observation (episode_id, effective_at DESC);

CREATE TABLE escalation (
    id              uuid PRIMARY KEY,
    patient_id      uuid NOT NULL,
    episode_id      uuid REFERENCES pregnancy_episode (id),
    facility_id     uuid NOT NULL,
    source_type     varchar(20) NOT NULL,    -- OBSERVATION, EPDS, SYMPTOM, OVERDUE_VISIT
    source_id       uuid,
    severity        varchar(20) NOT NULL,    -- ROUTINE, URGENT, EMERGENT
    severity_rank   smallint NOT NULL,       -- 0 = EMERGENT, 1 = URGENT, 2 = ROUTINE (clinically correct sort)
    reason          varchar(500) NOT NULL,
    status          varchar(20) NOT NULL,    -- OPEN, ACKNOWLEDGED, IN_PROGRESS, RESOLVED
    assigned_to     uuid,
    idempotency_key varchar(80) NOT NULL UNIQUE,
    raised_by       uuid,
    raised_at       timestamptz NOT NULL DEFAULT now(),
    acknowledged_at timestamptz,
    resolved_at     timestamptz,
    resolution_note text,
    version         bigint NOT NULL DEFAULT 0
);
CREATE INDEX escalation_queue_idx ON escalation (facility_id, status, severity_rank, raised_at);

CREATE TABLE referral (
    id            uuid PRIMARY KEY,
    patient_id    uuid NOT NULL,
    episode_id    uuid REFERENCES pregnancy_episode (id),
    escalation_id uuid REFERENCES escalation (id),
    type          varchar(30) NOT NULL,      -- MENTAL_HEALTH, OBSTETRIC_EMERGENCY, NICU, LACTATION
    status        varchar(20) NOT NULL,      -- REQUESTED, SCHEDULED, ATTENDED, DECLINED, CANCELLED
    destination   varchar(200),
    requested_at  timestamptz NOT NULL DEFAULT now(),
    scheduled_for timestamptz,
    attended_at   timestamptz,
    notes         text,
    requested_by  uuid
);

CREATE TABLE epds_screening (
    id              uuid PRIMARY KEY,
    patient_id      uuid NOT NULL,
    episode_id      uuid NOT NULL REFERENCES pregnancy_episode (id),
    phase           varchar(12) NOT NULL,    -- ANTENATAL, POSTNATAL
    administered_at timestamptz NOT NULL,
    administered_by uuid NOT NULL,
    answers         smallint[] NOT NULL,     -- 10 items, each 0..3
    total_score     smallint NOT NULL CHECK (total_score BETWEEN 0 AND 30),
    self_harm_flag  boolean NOT NULL,        -- item 10 > 0
    risk_level      varchar(12) NOT NULL,    -- LOW, ELEVATED, HIGH, URGENT
    escalation_id   uuid REFERENCES escalation (id),
    CHECK (array_length(answers, 1) = 10)
);

CREATE TABLE delivery (
    id            uuid PRIMARY KEY,
    episode_id    uuid NOT NULL UNIQUE REFERENCES pregnancy_episode (id),
    patient_id    uuid NOT NULL,
    facility_id   uuid NOT NULL,
    delivered_at  timestamptz NOT NULL,
    mode          varchar(30) NOT NULL,      -- SVD, ASSISTED_VAGINAL, CS_ELECTIVE, CS_EMERGENCY
    outcome       varchar(20) NOT NULL,      -- LIVE_BIRTH, STILLBIRTH
    blood_loss_ml integer,
    complications text,
    attended_by   uuid,
    created_at    timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE newborn (
    id                     uuid PRIMARY KEY,
    delivery_id            uuid NOT NULL REFERENCES delivery (id),
    patient_id             uuid,             -- newborn's own MPI record (null for stillbirth)
    sex                    varchar(10) NOT NULL,
    apgar_1                smallint CHECK (apgar_1 BETWEEN 0 AND 10),
    apgar_5                smallint CHECK (apgar_5 BETWEEN 0 AND 10),
    birth_weight_g         integer CHECK (birth_weight_g BETWEEN 200 AND 7000),
    gestational_weeks      smallint,
    nicu_handoff           boolean NOT NULL DEFAULT false,
    nicu_reason            varchar(300),
    birth_registration_no  varchar(40),
    birth_registered_at    date
);

CREATE TABLE postpartum_visit (
    id                       uuid PRIMARY KEY,
    episode_id               uuid NOT NULL REFERENCES pregnancy_episode (id),
    patient_id               uuid NOT NULL,
    facility_id              uuid NOT NULL,
    type                     varchar(10) NOT NULL,   -- H24, H72, W2, W6
    due_at                   timestamptz NOT NULL,
    window_end               timestamptz NOT NULL,
    status                   varchar(20) NOT NULL,   -- SCHEDULED, COMPLETED, OVERDUE, MISSED
    completed_at             timestamptz,
    systolic                 smallint,
    diastolic                smallint,
    lochia                   varchar(20),            -- NORMAL, HEAVY, FOUL_SMELLING, ABSENT
    wound_status             varchar(20),            -- HEALING, INFECTED, DEHISCED, NOT_APPLICABLE
    lactation_notes          text,
    contraception_counselled boolean,
    contraception_method     varchar(60),
    notes                    text,
    completed_by             uuid,
    overdue_escalation_id    uuid,
    version                  bigint NOT NULL DEFAULT 0,
    UNIQUE (episode_id, type)
);
CREATE INDEX ppv_overdue_idx ON postpartum_visit (status, window_end);

CREATE TABLE immunization (
    id              uuid PRIMARY KEY,
    patient_id      uuid NOT NULL,
    code_system     varchar(120) NOT NULL,
    code            varchar(40) NOT NULL,
    code_display    varchar(200),
    code_version    varchar(30),
    dose_number     smallint NOT NULL,
    due_date        date NOT NULL,
    status          varchar(20) NOT NULL,    -- DUE, COMPLETED, MISSED, NOT_DONE
    administered_at timestamptz,
    lot_number      varchar(40),
    administered_by uuid,
    origin          varchar(30) NOT NULL     -- NEWBORN_STARTER, MATERNAL
);
CREATE INDEX immunization_due_idx ON immunization (patient_id, due_date);
