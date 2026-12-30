-- KRA eTIMS fiscalization boundary. Self-contained: stores a snapshot of what must be signed, never references billing tables.
-- Clinical flows never read or wait on these tables.
CREATE TABLE fiscal_document (
    id                       uuid PRIMARY KEY,
    facility_id              uuid NOT NULL,
    reference_type           varchar(20) NOT NULL,   -- INVOICE, ADJUSTMENT (opaque to this module)
    reference_id             uuid NOT NULL,
    doc_type                 varchar(20) NOT NULL,   -- INVOICE, CREDIT_NOTE, DEBIT_NOTE
    status                   varchar(30) NOT NULL,   -- PENDING_FISCALIZATION, FISCALIZED, FAILED_RETRYABLE, RECONCILIATION_REQUIRED
    idempotency_key          varchar(80) NOT NULL UNIQUE,
    document_number          varchar(40) NOT NULL,
    original_document_number varchar(40),            -- set for credit/debit notes
    issued_at                timestamptz NOT NULL,
    currency                 varchar(3) NOT NULL,
    tax_total                numeric(14,2) NOT NULL,
    total                    numeric(14,2) NOT NULL,
    attempts                 integer NOT NULL DEFAULT 0,
    next_attempt_at          timestamptz NOT NULL DEFAULT now(),
    last_error               varchar(500),
    etims_invoice_no         varchar(60),            -- KRA-assigned identifiers / control-unit metadata
    receipt_no               varchar(60),
    control_code             varchar(120),
    verification_url         varchar(300),
    fiscalized_at            timestamptz,
    request_hash             varchar(64),
    dead_lettered_at         timestamptz,
    reconciled_by            uuid,
    reconciled_at            timestamptz,
    created_at               timestamptz NOT NULL DEFAULT now(),
    version                  bigint NOT NULL DEFAULT 0
);
CREATE INDEX fiscal_due_idx ON fiscal_document (next_attempt_at) WHERE status IN ('PENDING_FISCALIZATION','FAILED_RETRYABLE');
CREATE INDEX fiscal_recon_idx ON fiscal_document (facility_id, status);
CREATE INDEX fiscal_reference_idx ON fiscal_document (reference_id);

CREATE TABLE fiscal_document_line (
    id                 uuid PRIMARY KEY,
    fiscal_document_id uuid NOT NULL REFERENCES fiscal_document (id) ON DELETE CASCADE,
    line_no            smallint NOT NULL,
    description        varchar(300) NOT NULL,
    tariff_code        varchar(40),
    quantity           numeric(10,2) NOT NULL,
    unit_price         numeric(14,2) NOT NULL,
    tax_class          varchar(2) NOT NULL,           -- eTIMS tax class code (mapping unverified)
    tax_rate           numeric(5,2) NOT NULL,
    tax_amount         numeric(14,2) NOT NULL,
    line_total         numeric(14,2) NOT NULL,
    UNIQUE (fiscal_document_id, line_no)
);

-- Raw request/response payloads (encrypted) kept for dispute resolution and KRA audit.
CREATE TABLE fiscal_exchange (
    id                 uuid PRIMARY KEY,
    fiscal_document_id uuid NOT NULL REFERENCES fiscal_document (id),
    direction          varchar(10) NOT NULL,  -- REQUEST, RESPONSE
    payload_hash       varchar(64) NOT NULL,
    payload_enc        text NOT NULL,
    status_code        varchar(40),
    occurred_at        timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX fiscal_exchange_doc_idx ON fiscal_exchange (fiscal_document_id, occurred_at);
