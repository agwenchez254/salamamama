-- Weekly duty roster for clinical staff. Times are local wall-clock in the facility zone (hms.roster.zone), stored as minutes after midnight.
CREATE TABLE duty_shift (
    id          uuid PRIMARY KEY,
    facility_id uuid NOT NULL,
    user_id     uuid NOT NULL,
    day_of_week smallint NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),   -- ISO: 1 = Monday ... 7 = Sunday
    start_minute smallint NOT NULL,   -- minutes after local midnight, so no database or JVM time zone can shift a shift
    end_minute   smallint NOT NULL,
    created_by  uuid,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK (start_minute >= 0 AND end_minute <= 1440 AND end_minute > start_minute)
);
CREATE INDEX duty_shift_facility_idx ON duty_shift (facility_id, day_of_week);
CREATE INDEX duty_shift_user_idx ON duty_shift (user_id, day_of_week);

-- Days a practitioner is away (leave, training). An off day cancels that date's shifts.
CREATE TABLE duty_off (
    id          uuid PRIMARY KEY,
    facility_id uuid NOT NULL,
    user_id     uuid NOT NULL,
    off_date    date NOT NULL,
    reason      varchar(300),
    created_by  uuid,
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, off_date)
);
CREATE INDEX duty_off_facility_idx ON duty_off (facility_id, off_date);
