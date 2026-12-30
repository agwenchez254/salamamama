CREATE SEQUENCE invoice_no_seq START 1000;

CREATE TABLE invoice (
    id              uuid PRIMARY KEY,
    number          varchar(30) NOT NULL UNIQUE,
    patient_id      uuid NOT NULL,
    encounter_id    uuid,
    facility_id     uuid NOT NULL,
    status          varchar(20) NOT NULL,    -- DRAFT, ISSUED, PAID, VOID
    currency        varchar(3) NOT NULL,
    subtotal        numeric(14,2) NOT NULL DEFAULT 0,
    tax_total       numeric(14,2) NOT NULL DEFAULT 0,
    total           numeric(14,2) NOT NULL DEFAULT 0,
    idempotency_key varchar(80) NOT NULL UNIQUE,
    issued_at       timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    version         bigint NOT NULL DEFAULT 0
);
CREATE INDEX invoice_patient_idx ON invoice (patient_id, created_at DESC);

CREATE TABLE invoice_line (
    id           uuid PRIMARY KEY,
    invoice_id   uuid NOT NULL REFERENCES invoice (id) ON DELETE CASCADE,
    line_no      smallint NOT NULL,
    description  varchar(300) NOT NULL,
    tariff_code  varchar(40),
    quantity     numeric(10,2) NOT NULL CHECK (quantity > 0),
    unit_price   numeric(14,2) NOT NULL CHECK (unit_price >= 0),
    tax_class    varchar(2) NOT NULL DEFAULT 'A',        -- eTIMS tax class code; mapping to rates is configuration (verify)
    tax_rate     numeric(5,2) NOT NULL DEFAULT 0,
    tax_amount   numeric(14,2) NOT NULL DEFAULT 0,
    line_total   numeric(14,2) NOT NULL,
    UNIQUE (invoice_id, line_no)
);

CREATE TABLE adjustment (
    id              uuid PRIMARY KEY,
    invoice_id      uuid NOT NULL REFERENCES invoice (id),
    type            varchar(20) NOT NULL,    -- CREDIT_NOTE, DISCOUNT, WRITE_OFF
    amount          numeric(14,2) NOT NULL CHECK (amount > 0),
    reason          varchar(500) NOT NULL,
    idempotency_key varchar(80) NOT NULL UNIQUE,
    created_by      uuid NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE claim (
    id              uuid PRIMARY KEY,
    invoice_id      uuid NOT NULL REFERENCES invoice (id),
    payer           varchar(30) NOT NULL,    -- SHA, PRIVATE_INSURER
    status          varchar(20) NOT NULL,    -- DRAFT, SUBMITTED, ACCEPTED, REJECTED, PAID
    external_ref    varchar(80),
    submitted_at    timestamptz,
    responded_at    timestamptz,
    rejection_reason varchar(500),
    idempotency_key varchar(80) NOT NULL UNIQUE,
    version         bigint NOT NULL DEFAULT 0
);
