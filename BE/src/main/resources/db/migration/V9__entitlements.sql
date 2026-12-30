-- Facility subscriptions. Gating is enforced server-side by @RequiresFeature.
CREATE TABLE subscription (
    id          uuid PRIMARY KEY,
    facility_id uuid NOT NULL REFERENCES facility (id),
    feature     varchar(40) NOT NULL,      -- CORE_HMS, MATERNAL_SALAMAMAMA, HRMS_PAYROLL_ADDON, ETIMS_SHA_CONNECTOR
    status      varchar(20) NOT NULL,      -- ACTIVE, SUSPENDED
    starts_at   timestamptz NOT NULL DEFAULT now(),
    ends_at     timestamptz,
    updated_by  uuid,
    updated_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (facility_id, feature)
);

-- Existing facilities keep the core product when this migration is applied to a live system.
INSERT INTO subscription (id, facility_id, feature, status)
SELECT gen_random_uuid(), id, 'CORE_HMS', 'ACTIVE' FROM facility;
