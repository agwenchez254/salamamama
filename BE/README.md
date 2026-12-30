# UzimaLedger backend (with SalamaMama maternal care)

Modular-monolith HMS: Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 17 + Flyway.
Java package root stays `app.hms` and the Maven artifact `hms-backend` (renaming those is churn without benefit).

> **Clinical safety.** Everything clinical here is decision support. Thresholds (blood pressure, EPDS, ANC schedule) and
> code mappings (LOINC, ICD-10, vaccines) are reference defaults that **must be reviewed by clinical governance** before use.

## Modules and allowed dependencies

| Module | Purpose | May depend on |
|---|---|---|
| `shared` (open) | coding, crypto, security principal, web errors, FHIR helpers | – |
| `audit` | append-only audit log (DB-trigger enforced) | shared |
| `entitlements` | per-facility feature subscriptions; server-side gating (`@RequiresFeature`) | audit, shared |
| `auth` | login, refresh rotation, lockout, break-glass | audit, shared |
| `patient` | MPI, consent, DSAR, encounters, ward queue, access policy | audit, auth, entitlements, shared |
| `appointment` | booking (DB exclusion constraints stop double-booking) | patient, audit, entitlements, shared |
| `maternalcare` (SalamaMama) | pregnancy episodes, ANC, EPDS, delivery, postpartum, escalations, FHIR | patient, audit, entitlements, shared |
| `billing` | invoices, adjustments, payer claims | patient, fiscal_etims, entitlements, audit, shared |
| `fiscal_etims` | KRA eTIMS queue behind `FiscalizationPort`; never touches clinical/billing tables | audit, entitlements, shared |
| `hr_payroll` (add-on) | HRMS and payroll; gated by `HRMS_PAYROLL_ADDON` | audit, entitlements, shared |

`ModularityTests` runs `ApplicationModules.verify()` and generates PlantUML under `target/spring-modulith-docs`.

## Feature gating

Features: `CORE_HMS`, `MATERNAL_SALAMAMAMA`, `HRMS_PAYROLL_ADDON`, `ETIMS_SHA_CONNECTOR`. An aspect runs before method security,
so an unsubscribed feature answers **403** regardless of role. `GET /api/v1/entitlements/me` tells the UI what to show; the UI is
never the control. Activation is data only (`PUT /api/v1/entitlements/facilities/{id}/{feature}`, ADMIN); the HR/payroll tables
already exist in the schema, so no clinical or billing table changes when the add-on is switched on.
Dev seed: facility 1 has everything **except** `HRMS_PAYROLL_ADDON`.

## Run locally

```bash
docker compose -f ../docker-compose.yml up -d          # Postgres on :5433
./mvnw spring-boot:run "-Dspring-boot.run.profiles=dev" # quotes needed in PowerShell; dev adds the demo seed (never in production)
# http://localhost:5000/swagger-ui.html   (login: POST /api/v1/auth/login)
./mvnw test                                             # unit + Modulith + Testcontainers integration
```

Demo users (password `ChangeMe!123`, dev profile only): `admin`, `obgyn`, `midwife`, `nurse`, `reception`, `billing`, `mother`, `nurse2`
(other facility), and `hr`, `payprep`, `finance`, `auditor`, `staff` (payroll roles; usable once the add-on is activated).

### Activating the HRMS add-on (demo)

1. Log in as `admin`; `PUT /api/v1/entitlements/facilities/00000000-0000-0000-0000-0000000000f1/HRMS_PAYROLL_ADDON` with `{"active":true}`.
2. `hr` creates employees (`POST /api/v1/hr/employees`).
3. `finance` attests the statutory rule set (`POST /api/v1/payroll/rule-sets/{id}/attest`). **Batches are refused until this happens.**
4. `payprep` creates, locks and submits a batch; `finance` approves; send; ingest bank statement.

## Configuration that must change for production

`hms.security.jwt-secret`, `hms.crypto.data-key`, `hms.crypto.blind-index-key` (dev defaults are public). Supply them from a secret manager,
not from files. Use TLS at the edge, restrict `hms.security.cors-origins`, and do not enable `db/seed`.

## State machines

**Fiscal document** (`fiscal_etims`): `PENDING_FISCALIZATION → FISCALIZED | FAILED_RETRYABLE`; `FAILED_RETRYABLE → FISCALIZED | RECONCILIATION_REQUIRED`
(rejection, or attempts exhausted); `RECONCILIATION_REQUIRED → PENDING_FISCALIZATION` (requeue) `| FISCALIZED` (manual, with evidence). Backoff 30s doubling to 1h.
Issuing an invoice only inserts a local row, so an eTIMS outage never blocks clinical or billing flows.

**Payroll batch**: `DRAFT → LOCKED (bank file + SHA-256) → PENDING_APPROVAL → SIGNED_APPROVED → SENT_TO_BANK_AWAITING_DISBURSEMENT →
DISBURSED | PARTIALLY_DISBURSED | FAILED`. Rejection returns to `DRAFT`. Failed lines are retried in a **new** batch (own approval).
Controls: approver ≠ preparer (service + DB check), `UNIQUE(employee, period) WHERE SETTLED` (double-pay backstop), unique
`(line, bank_ref)` (idempotent statement ingest), one original batch per facility/period, payslips released only after settlement or an audited override.

**Maternal escalation**: `OPEN → ACKNOWLEDGED → RESOLVED`; observation corrections are addenda (`AMENDED` + `supersedes_id`), nothing is overwritten.

## Standards conformance (what is and is not done)

| Area | Status |
|---|---|
| FHIR R4 | Read facades build Patient, Encounter, Observation, Condition, CarePlan, Immunization and Bundle JSON as plain maps; not validated against the official profiles/validator. TODO: HAPI validation in CI. |
| Coding | LOINC/ICD-10/SNOMED/UCUM values are embedded where used and **flagged for verification**. ICD-11, RxNorm: not implemented. |
| Security | JWT (HS256, 15 min) + rotating refresh, lockout, RBAC + facility ABAC + audited break-glass, AES-256-GCM field encryption, append-only audit, RFC 9457 errors. |
| Privacy (Kenya DPA 2019) | consent by purpose, DSAR with 30-day due date, claim submission gated on consent. Legal review pending. |
| eTIMS | Port + stub adapter only. |
| SHA claims | `ClaimGateway` logging stub only. |
| Payroll rules | Engine is unit-tested for mechanics; the seeded rule set is **unverified** and blocks batches until attested. |

## Unverified items to confirm before production

1. **KRA eTIMS OSCU/VSCU** message formats, endpoints, auth, tax-class codes, credit/debit-note and item/stock-sync rules, and the VAT/exemption treatment of medical services.
2. **SHA** claim payloads and tariffs.
3. **Statutory payroll**: PAYE bands and relief, NSSF tiers and limits, SHIF rate and minimum, Affordable Housing Levy, deductibility, insurance/pension/mortgage reliefs (not modelled), P9A layout (JSON only, no PDF).
4. Clinical thresholds and code sets (see the clinical-safety note).
5. HS256 → asymmetric signing and a KMS-held data key for production.

## Known gaps

No bank transport (file + checksum only), no PDF payslips/P9A, no real accounting adapter (`LoggingJournalAdapter` stands in for TathminiLedger),
no item/stock sync with eTIMS, no rate limiting, no refresh-token cleanup job. Frontend (`../FE`) is not started.
