-- HRMS & Payroll add-on tables. Always present (schema stays uniform across tenants) but every API is gated by HRMS_PAYROLL_ADDON.
-- No clinical or billing table is touched; there are no foreign keys into other modules.

CREATE TABLE hr_employee (
    id               uuid PRIMARY KEY,
    facility_id      uuid NOT NULL,
    user_id          uuid,                      -- link to app_user for EMPLOYEE self-service (no FK across modules)
    employee_no      varchar(30) NOT NULL,
    full_name        varchar(200) NOT NULL,
    email            varchar(200),
    job_title        varchar(120),
    department       varchar(120),
    line_manager_id  uuid REFERENCES hr_employee (id),
    status           varchar(20) NOT NULL,      -- ACTIVE, OFFBOARDING, EXITED
    hired_on         date NOT NULL,
    exited_on        date,
    pay_profile      varchar(30) NOT NULL,      -- WITH_ALLOWANCES, WITHOUT_ALLOWANCES
    basic_salary     numeric(14,2) NOT NULL CHECK (basic_salary >= 0),
    kra_pin_enc      text,                      -- AES-256-GCM
    nssf_no_enc      text,
    shif_no_enc      text,
    bank_code        varchar(20),
    bank_account_enc text,
    version          bigint NOT NULL DEFAULT 0,
    UNIQUE (facility_id, employee_no)
);

CREATE TABLE hr_allowance (
    id          uuid PRIMARY KEY,
    employee_id uuid NOT NULL REFERENCES hr_employee (id) ON DELETE CASCADE,
    name        varchar(80) NOT NULL,
    amount      numeric(14,2) NOT NULL CHECK (amount >= 0),
    taxable     boolean NOT NULL DEFAULT true
);

-- Versioned statutory parameters. A rule set must be attested (verified) by a finance approver before it can drive a batch.
CREATE TABLE hr_statutory_rule_set (
    id               uuid PRIMARY KEY,
    code             varchar(30) NOT NULL UNIQUE,
    effective_from   date NOT NULL,
    personal_relief  numeric(12,2) NOT NULL,
    nssf_rate        numeric(6,4) NOT NULL,
    nssf_lel         numeric(14,2) NOT NULL,     -- lower earnings limit
    nssf_uel         numeric(14,2) NOT NULL,     -- upper earnings limit
    shif_rate        numeric(6,4) NOT NULL,
    shif_min         numeric(12,2) NOT NULL,
    ahl_rate         numeric(6,4) NOT NULL,      -- employee and employer rates assumed equal
    nssf_deductible  boolean NOT NULL,
    shif_deductible  boolean NOT NULL,
    ahl_deductible   boolean NOT NULL,
    verified         boolean NOT NULL DEFAULT false,
    verified_by      uuid,
    verified_at      timestamptz,
    notes            text
);
CREATE TABLE hr_paye_band (
    rule_set_id uuid NOT NULL REFERENCES hr_statutory_rule_set (id) ON DELETE CASCADE,
    band_no     smallint NOT NULL,
    upper_limit numeric(14,2),                  -- cumulative monthly upper bound; NULL = no cap
    rate        numeric(6,4) NOT NULL,
    PRIMARY KEY (rule_set_id, band_no)
);

-- Reference data. UNVERIFIED: figures reflect publicly reported rates at the time of writing and MUST be confirmed
-- against current KRA / NSSF / SHA / Housing Levy notices (and Finance Act changes) before anyone attests this rule set.
INSERT INTO hr_statutory_rule_set (id, code, effective_from, personal_relief, nssf_rate, nssf_lel, nssf_uel, shif_rate, shif_min, ahl_rate,
                                   nssf_deductible, shif_deductible, ahl_deductible, verified, notes)
VALUES ('00000000-0000-0000-0000-00000000ee01', 'KE-2025-02', DATE '2025-02-01', 2400.00, 0.0600, 8000.00, 72000.00, 0.0275, 300.00, 0.0150,
        true, true, true, false,
        'Seed values pending verification. Excludes insurance relief (SHIF 15%) and pension/mortgage reliefs: TODO.');
INSERT INTO hr_paye_band (rule_set_id, band_no, upper_limit, rate) VALUES
 ('00000000-0000-0000-0000-00000000ee01', 1,  24000.00, 0.1000),
 ('00000000-0000-0000-0000-00000000ee01', 2,  32333.00, 0.2500),
 ('00000000-0000-0000-0000-00000000ee01', 3, 500000.00, 0.3000),
 ('00000000-0000-0000-0000-00000000ee01', 4, 800000.00, 0.3250),
 ('00000000-0000-0000-0000-00000000ee01', 5,      NULL, 0.3500);

CREATE TABLE payroll_batch (
    id                uuid PRIMARY KEY,
    facility_id       uuid NOT NULL,
    period            varchar(7) NOT NULL,         -- YYYY-MM
    rule_set_id       uuid NOT NULL REFERENCES hr_statutory_rule_set (id),
    status            varchar(40) NOT NULL,     -- DRAFT, LOCKED, PENDING_APPROVAL, SIGNED_APPROVED, SENT_TO_BANK_AWAITING_DISBURSEMENT, PARTIALLY_DISBURSED, DISBURSED, FAILED, CANCELLED
    parent_batch_id   uuid REFERENCES payroll_batch (id),   -- set on retry batches
    idempotency_key   varchar(80) NOT NULL UNIQUE,
    prepared_by       uuid NOT NULL,
    locked_at         timestamptz,
    bank_file         text,
    bank_file_sha256  varchar(64),
    submitted_at      timestamptz,
    approved_by       uuid,
    approved_at       timestamptz,
    rejected_reason   varchar(500),
    sent_at           timestamptz,
    total_gross       numeric(16,2) NOT NULL DEFAULT 0,
    total_net         numeric(16,2) NOT NULL DEFAULT 0,
    created_at        timestamptz NOT NULL DEFAULT now(),
    version           bigint NOT NULL DEFAULT 0,
    CHECK (approved_by IS NULL OR approved_by <> prepared_by)       -- maker-checker enforced in the database too
);
-- One original (non-retry) batch per facility and period.
CREATE UNIQUE INDEX payroll_one_original_uq ON payroll_batch (facility_id, period) WHERE parent_batch_id IS NULL AND status <> 'CANCELLED';

CREATE TABLE payroll_line (
    id                 uuid PRIMARY KEY,
    batch_id           uuid NOT NULL REFERENCES payroll_batch (id),
    period             varchar(7) NOT NULL,
    employee_id        uuid NOT NULL REFERENCES hr_employee (id),
    employee_no        varchar(30) NOT NULL,
    full_name          varchar(200) NOT NULL,
    pay_profile        varchar(30) NOT NULL,
    basic              numeric(14,2) NOT NULL,
    allowances         numeric(14,2) NOT NULL,
    gross              numeric(14,2) NOT NULL,
    nssf               numeric(14,2) NOT NULL,
    shif               numeric(14,2) NOT NULL,
    ahl                numeric(14,2) NOT NULL,
    taxable_pay        numeric(14,2) NOT NULL,
    tax_charged        numeric(14,2) NOT NULL,
    personal_relief    numeric(14,2) NOT NULL,
    paye               numeric(14,2) NOT NULL,
    net                numeric(14,2) NOT NULL CHECK (net >= 0),
    employer_nssf      numeric(14,2) NOT NULL,
    employer_ahl       numeric(14,2) NOT NULL,
    bank_code          varchar(20),
    bank_account_enc   text,
    bank_status        varchar(20) NOT NULL DEFAULT 'PENDING',   -- PENDING, SETTLED, FAILED
    failure_reason     varchar(300),
    bank_ref           varchar(60),
    settled_at         timestamptz,
    retried_in_batch   uuid REFERENCES payroll_batch (id),
    payslip_released   boolean NOT NULL DEFAULT false,
    release_override_by uuid,
    release_override_reason varchar(500),
    version            bigint NOT NULL DEFAULT 0,
    UNIQUE (batch_id, employee_id)
);
-- Double-pay prevention: an employee can be SETTLED at most once per period across all batches (originals and retries).
CREATE UNIQUE INDEX payroll_line_settled_once ON payroll_line (employee_id, period) WHERE bank_status = 'SETTLED';

-- Bank statement ingestion log; (line, bank_ref) uniqueness makes re-ingesting the same statement a no-op.
CREATE TABLE payroll_bank_result (
    id          uuid PRIMARY KEY,
    line_id     uuid NOT NULL REFERENCES payroll_line (id),
    bank_ref    varchar(60) NOT NULL,
    status      varchar(20) NOT NULL,
    reason      varchar(300),
    received_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (line_id, bank_ref)
);

-- Outbound journal to external accounting (e.g. TathminiLedger). Transactional outbox; one journal per original batch.
CREATE TABLE payroll_journal_outbox (
    id              uuid PRIMARY KEY,
    batch_id        uuid NOT NULL UNIQUE REFERENCES payroll_batch (id),
    idempotency_key varchar(80) NOT NULL UNIQUE,
    payload         text NOT NULL,
    status          varchar(20) NOT NULL,       -- PENDING, SENT
    attempts        integer NOT NULL DEFAULT 0,
    last_error      varchar(500),
    created_at      timestamptz NOT NULL DEFAULT now(),
    sent_at         timestamptz
);

CREATE TABLE hr_onboarding_checklist (
    id          uuid PRIMARY KEY,
    employee_id uuid NOT NULL REFERENCES hr_employee (id),
    created_by  uuid NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE hr_onboarding_item (
    id           uuid PRIMARY KEY,
    checklist_id uuid NOT NULL REFERENCES hr_onboarding_checklist (id) ON DELETE CASCADE,
    sort_no      smallint NOT NULL,
    label        varchar(200) NOT NULL,
    checked      boolean NOT NULL DEFAULT false,
    checked_by   uuid,
    checked_at   timestamptz,
    CHECK ((checked AND checked_by IS NOT NULL AND checked_at IS NOT NULL) OR (NOT checked))
);

CREATE TABLE hr_asset (
    id          uuid PRIMARY KEY,
    facility_id uuid NOT NULL,
    asset_tag   varchar(40) NOT NULL UNIQUE,
    serial_no   varchar(80) UNIQUE,
    category    varchar(40) NOT NULL,
    description varchar(200) NOT NULL,
    status      varchar(20) NOT NULL            -- AVAILABLE, ASSIGNED, RETIRED
);
CREATE TABLE hr_asset_assignment (
    id             uuid PRIMARY KEY,
    asset_id       uuid NOT NULL REFERENCES hr_asset (id),
    employee_id    uuid NOT NULL REFERENCES hr_employee (id),
    assigned_at    timestamptz NOT NULL DEFAULT now(),
    assigned_by    uuid NOT NULL,
    returned_at    timestamptz,
    cleared_by     uuid,
    condition_note varchar(300)
);
-- Serialised custody: one custodian at a time.
CREATE UNIQUE INDEX hr_asset_one_custodian_uq ON hr_asset_assignment (asset_id) WHERE returned_at IS NULL;
