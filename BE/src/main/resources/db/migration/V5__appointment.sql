CREATE TABLE appointment (
    id              uuid PRIMARY KEY,
    patient_id      uuid NOT NULL,
    practitioner_id uuid NOT NULL,
    facility_id     uuid NOT NULL,
    start_at        timestamptz NOT NULL,
    end_at          timestamptz NOT NULL,
    status          varchar(20) NOT NULL,    -- BOOKED, CHECKED_IN, COMPLETED, CANCELLED, NO_SHOW
    type            varchar(30) NOT NULL,    -- ANC, PNC, OPD, FOLLOW_UP
    reason          varchar(500),
    created_by      uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0,
    CHECK (end_at > start_at)
);
CREATE INDEX appointment_patient_idx ON appointment (patient_id, start_at);

-- Race-free conflict detection: concurrent bookings cannot both commit.
ALTER TABLE appointment ADD CONSTRAINT appointment_practitioner_no_overlap
    EXCLUDE USING gist (practitioner_id WITH =, tstzrange(start_at, end_at) WITH &&)
    WHERE (status IN ('BOOKED','CHECKED_IN'));
ALTER TABLE appointment ADD CONSTRAINT appointment_patient_no_overlap
    EXCLUDE USING gist (patient_id WITH =, tstzrange(start_at, end_at) WITH &&)
    WHERE (status IN ('BOOKED','CHECKED_IN'));
