# UzimaLedger: end-to-end test guide by user journey

Everything below runs locally with the **dev profile** (demo data, never for production).
Where a step has no screen yet it says **API**: use Swagger UI at http://localhost:5000/swagger-ui.html (log in via `POST /api/v1/auth/login`, copy `accessToken`, click **Authorize**).

> **Every screen now has a page**, including appointments, admit/discharge, delivery, immunizations, referrals, onboarding/assets/offboarding, audit log, emergency access, the mother's portal, the duty roster, patient self-booking and **My patients**. The one exception is rule-set verification (section 7), which is API only.
> **Things that apply on every page:** after sign-in the menu opens on **Dashboard**; a footer sits at the bottom of each page; every clickable row or card shows a pointer and a hover tint; searches run as you type (about 300 ms after you stop) with no Search button, except the audit log, which keeps **Apply** because it has several filters. The palette tab on the right edge (see 13) changes the colours.

## 0. Start the system

```bash
cd hms
docker compose up -d                                    # PostgreSQL on :5433
cd BE && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev     # API on http://localhost:5000
cd ../FE && npm install && npm start                    # UI on http://localhost:4200
```

First boot applies the Flyway migrations and the dev seed. To reset to a clean state: `docker compose down -v` then start again.

**Demo accounts** (password `ChangeMe!123` for all; five failed attempts lock an account for 15 minutes).

| User | Role | Facility | Use it for |
|---|---|---|---|
| `superadmin` | SUPER_ADMIN | none (platform) | **switching add-on modules per facility** (UI: Subscriptions) |
| `admin` | ADMIN | none | audit log, break-glass review, eTIMS outage toggle (cannot change subscriptions) |
| `reception` | RECEPTIONIST | Demo Referral Hospital | patient registration, opening encounters, ward queue |
| `nurse`, `midwife`, `obgyn` | clinicians | Demo Referral Hospital | queue, SalamaMama |
| `mother` | PATIENT_MOTHER (linked to Amina Wanjiru) | Demo Referral Hospital | own-record API access |
| `billing` | BILLING | Demo Referral Hospital | invoices, eTIMS |
| `hr` | HR_MANAGER | Demo Referral Hospital | employees (needs the add-on) |
| `payprep` | PAYROLL_PREPARER | Demo Referral Hospital | payroll maker |
| `finance` | FINANCE_APPROVER | Demo Referral Hospital | payroll checker |
| `auditor` | AUDITOR | Demo Referral Hospital | read-only payroll |
| `staff` | EMPLOYEE | Demo Referral Hospital | own payslips |
| `nurse2` | NURSE | **Demo Sub-County Clinic** | cross-facility denial and break-glass |

**Useful IDs** (dev seed): facility 1 `00000000-0000-0000-0000-0000000000f1`, patient Amina Wanjiru `00000000-0000-0000-0000-0000000000b1`, ANC ward `00000000-0000-0000-0000-0000000000a1`, user `staff` `00000000-0000-0000-0000-0000000000d5`, user `obgyn` `00000000-0000-0000-0000-0000000000c2`.

Facility 1 starts with the core product, SalamaMama and the eTIMS connector. **HR & Payroll is not subscribed**, on purpose, so the gate is visible.

---

## 1. Platform super admin (`superadmin`) and administrator (`admin`)

**Goal:** the vendor-side operator switches modules on and off; a facility's admin inspects the audit trail.

1. Sign in as `superadmin`. The home page and menu show only **Subscriptions**.
2. **Subscriptions** lists both facilities with four modules each. Demo Referral Hospital shows Core, SalamaMama and eTIMS **Active**, and HR & Payroll **Not active**.
3. Click **Activate** next to *HR & Payroll add-on* for Demo Referral Hospital, then **Confirm activate** → "activated" message. (Do this before sections 6–8.) *Core HMS* has no switch; the server refuses to suspend it.
4. Click **Suspend** → **Confirm suspend**: HR and payroll access disappears immediately for that facility (see 6.1). Data is kept.
5. **Expected:** as `admin`, **API** `PUT /api/v1/entitlements/facilities/…f1/HRMS_PAYROLL_ADDON` → **403**, and `GET /api/v1/entitlements/facilities` → 403. Only `superadmin` can switch modules.
6. **Audit:** as `admin` or `superadmin`, open **Audit log** in the menu. Filter by *Break-glass only*, a patient ID or a user ID; the entitlement changes show who, when and what. Rows are read only. As `nurse`, `/audit` redirects home and `GET /api/v1/audit` → **403**.
7. **Expected:** neither `admin` nor `superadmin` can read clinical data: `GET /api/v1/patients/…b1` → 403. `superadmin` also has no ward queue, billing or HR access.

## 2. Receptionist (`reception`): front desk and ward queue

1. Sign in as `reception`. The menu shows **Patients**, **Appointments** and **Ward queue**.
2. **Patients** → search `Amina` → she appears; searching for a name that does not exist shows "No patient found" with a **Register patient** button.
3. **Register patient**: given name `Zawadi`, family name `Mwangi`, a past date of birth, sex *Female*, national ID `12345678`.
   - Leave the name blank and submit → the field is flagged, nothing is sent.
   - Pick a future date of birth → rejected.
   - Register successfully → you land on her record with a "Registered" message and an MRN.
   - Register someone else with the same national ID → the server refuses with a duplicate message that names the existing MRN. (Only the national ID is checked; two people with the same name are allowed.)
4. On her record, **Consent**: choose *Sharing with another provider* + *Patient consent* → a recipient field appears and is required. Record it → it appears in the list as *Granted*. Record *Withdrawn* for the same purpose → both rows are kept, newest first.
5. **Check in**: choose *Outpatient*, a ward, reason "Headache" → "Checked in and waiting". Open **Ward queue** → Zawadi is listed, status ARRIVED. For *Emergency*, the server caps the priority at "Very urgent".
6. As `reception`, the queue has no **Action** column. Triage is for clinicians (see section 3).
4. Change **Sort by** to *Waiting time* and *Patient name*. Expected: the list re-sorts and a screen reader announces the new sort.
7. **Expected:** reception sees no SalamaMama, invoices or payroll items in the menu. Opening `/maternal` in the address bar sends you back to the home page.
8. **Appointments** (menu): **Book appointment** → search `Amina`, choose her, pick a clinician (e.g. the OB/GYN), a date, time and length, reason "ANC review" → she appears in the list as *Booked*.
   - Book the same clinician at an overlapping time → "already has an appointment in that window" (conflict).
   - **Reschedule** moves it; **Arrived** changes the status; **Open visit** (shown once arrived) goes to her record so you can check her in. Marking an appointment arrived does **not** add her to the ward queue.
   - **No-show**, **Cancel** and **Complete** follow the same pattern. The clinician list comes from `GET /api/v1/auth/practitioners` (covered by an automated test).

## 3. Nurse / midwife / OB-GYN: SalamaMama maternal care

Sign in as `midwife`.

1. **Ward queue**: the patient is listed. As `nurse`, click **Triage** on a row, pick priority **1 Immediate** → the row moves to the top and its status becomes TRIAGED. **Start** marks it in progress. Triaging a patient already started shows a conflict message and refreshes the row.
   - **Admit** on a row: choose a ward, then a free bed, **Admit to bed**. The visit becomes inpatient and the bed no longer appears in the free list. (Try the same bed from a second browser to see the conflict message.)
   - **Discharge** on a row → confirm. The patient leaves the queue and the bed is freed. As `billing`, an empty draft invoice for that visit then appears under the patient's invoices (see section 5). After the 30-second auto-refresh, a screen reader announces a new urgent patient.
2. **Mothers (SalamaMama)** → search `Amina` → **Open**.
3. **Open an episode**: LMP about 24 weeks ago, gravida 2, parity 1 → the header shows gestational age, EDD and G/P. A second attempt for the same patient → "already has an active episode" (409).
4. **Antenatal visits** tab: visits are scheduled. Record the first one (fundal height 24, FHR 140, movement *Normal*, BP 118/76) → "Visit saved".
   - Record another with movement **Reduced** → check the **Timeline** tab for a new escalation entry.
5. **Blood pressure** tab: record 170 / 115 → a prominent alert appears immediately, labelled decision support. Record 118 / 76 → no alert. (Alert thresholds are configurable defaults pending clinical review.)
6. **Mood screening (EPDS)** tab:
   - Answer 0 to everything except item 4 = 1 → total 1, risk LOW, no alert.
   - Submit again with items summing to 13 or more and item 10 = 0 → HIGH, referral created.
   - Submit with only item 10 = 1 (others 0) → **emergent** alert even though the total is 1. This is the self-harm override.
   - Leave an item unanswered → rejected; nothing is scored as zero.
7. **Escalations** (menu): the emergent items are first. **Acknowledge** → **Start** → **Resolve** with a note. Expected: each step announces itself; resolving twice or out of order shows a conflict message.
8. **Delivery & postpartum** tab → the **Record delivery** form: now, *Normal vaginal birth*, *Live birth*, blood loss 300, baby 1 female, weight 3200 g, Apgar 8 and 9, 39 weeks → **Save delivery**.
   - Expected: the episode becomes DELIVERED, four postpartum visits are scheduled, a newborn patient record and 14 immunization records are created. Saving a second delivery is refused.
   - Pick *Stillbirth*: the newborn section disappears. Pick a future time: the form refuses. *Add another baby* adds twins.
9. **Delivery & postpartum** tab: four visits with their windows. **Record visit** with BP 118/76, lochia *Normal*.
   - Record lochia **Heavy** or wound **Infected** → check the timeline/escalations for an alert.
10. **Overdue postpartum** (needs time to pass): the scheduler marks visits OVERDUE then MISSED. A late completion still works and is marked "completed late". Manual check: set the visit's `due_at` in the database into the past and wait for the next scheduler run, or call the scan from a test.
11. **Immunizations** tab: the mother's doses and *Baby* are listed separately. **Record as given** on a due dose (lot number optional) → it shows *Given*. A dose already given cannot be given again.
12. **Referrals** tab: **Create referral** (type *Mental health support*, destination text) → *Requested*. **Schedule** needs a date and time → *Scheduled*; then **Mark attended**. A scheduled referral cannot go back to requested (the server refuses).
13. **Corrections**: **API** `POST /api/v1/maternal/observations/{id}/correct` → the original becomes AMENDED and a new row supersedes it. Nothing is overwritten.

## 4. Mother (`mother`): the mother's portal

1. Sign in as `mother` (needs the SalamaMama module on, and a pregnancy episode opened for her in section 3). The menu shows **Dashboard**, **My care** and **Book appointment**. The home page has **no Facility plan** box (that is for staff only).
2. **My care** shows, in plain words: her due date and weeks pregnant, the next visit, antenatal and after-birth visits, and vaccines (*Due*, *Overdue* or *Given*). A box lists danger signs and tells her to go to the nearest facility. There are no raw scores, risk flags or alert details.
3. Before an episode exists, the page shows a friendly empty message.
4. **Expected:** she cannot open `/patients`, `/queue`, `/maternal`, `/appointments`, `/my-patients` or `/roster` (redirected home). Booking her own visit is covered in section 4a. **API** `GET /api/v1/maternal/patients/…b1/episodes` → 200 (own record); the same call for another patient id → **403**; any clinical `POST` → **403**.

## 4a. Duty roster, patient self-booking and My patients

**Goal:** the administrator sets who is on duty; a mother books against it; a clinician sees the patients booked on their shifts.
Seeded shifts (Africa/Nairobi time): `obgyn` Mon to Fri 08:00 to 17:00, `midwife` Mon to Sat 07:00 to 15:00, `nurse` Mon to Fri 14:00 to 22:00.

1. Sign in as `admin` → **Duty roster**. Pick a clinician; add a weekly shift (weekday, start, end) or a day off (date, reason). Overlapping shifts on one day (`409 shift-overlap`) and marking the same day off twice are refused. Everyone else with access sees the roster read only.
2. Sign in as `mother` → **Book appointment**. Choose a date: only clinicians on duty that day are listed. Choose one: only free slots appear (already booked times and days off are removed). Choose type and reason → **Book**. The visit shows under **My appointments**, where **Cancel** works once.
3. **Expected:** a slot someone else just took → refused (`409`), never a double booking; a time outside the doctor's duty hours → `422 outside-duty-hours`. A date with nobody on duty shows an empty state. **API:** `GET /api/v1/roster/on-duty?date=`, `GET /api/v1/roster/slots?practitionerId=&date=`, `POST /api/v1/my/appointments`; booking for another patient is impossible because the patient comes from the token. Her cancelling someone else's appointment → **404**.
4. Sign in as `obgyn` → **My patients**. **Today** shows the shift and the patients booked in it; **Upcoming** shows future bookings; **Previously attended** shows patients you handled. Type in the search box: results update by themselves. Click a row to open the patient (no Open button). `midwife` does not see the patient booked with `obgyn`.
5. **Expected:** `reception` and `mother` get **403** on `GET /api/v1/my/patients`.
6. Staff booking on the **Appointments** screen is not checked against the roster (only patient self-booking is). The patient picker there is a live search.

## 5. Billing officer (`billing`): invoices and eTIMS

1. Sign in as `billing` → **Invoices** → search `Amina` → **Open**.
2. **New draft invoice**: add two lines (e.g. "ANC consultation" 1 × 1500, tax 0; "Lab: haemoglobin" 1 × 500) → **Save draft**. Click **Save draft** twice quickly: only one invoice appears (idempotency key).
3. **Issue** → status ISSUED; eTIMS shows **Pending fiscalization**. Wait about a minute (or open **eTIMS queue** → *Retry due documents now*) → **Fiscalized**, with a KRA number and control code (stub values).
4. **Mark paid** → PAID. **Credit note** (amount 200, reason ≥ 5 characters) → a CREDIT_NOTE document appears under the invoice and goes through the same fiscal states.
5. **Outage test.**
   - As `admin`, **API** `POST /api/v1/dev/etims/outage?down=true` (dev profile only).
   - Create and issue another invoice. **Expected:** issuing succeeds immediately; eTIMS shows *Pending*, then after a retry *Retrying*. Nothing in billing or clinical flows is blocked.
   - `POST …/outage?down=false`, then **Retry due documents now** (the retry waits out its back-off, which starts at 30 seconds). It becomes *Fiscalized*.
   - After six failed attempts a document moves to *Needs reconciliation* (the attempts and back-off are configurable).
6. **Rejection test:** a line whose description contains the word `REJECT` is rejected by the stub → *Needs reconciliation* immediately. In **eTIMS queue** → filter *Needs reconciliation*:
   - **Re-queue** (reason required) → pending again (it will be rejected again by the stub), or
   - **Record KRA details manually** (invoice number, control code, reason) → *Fiscalized*.
7. **Expected:** a draft can be voided with a reason; an issued invoice cannot. As `nurse`, `GET /api/v1/billing/invoices/{id}` works (read-only) but issuing → 403.
8. **Claims** (**API**): `POST /api/v1/billing/invoices/{id}/claims` `{"payer":"SHA"}` → refused unless the patient has an active **BILLING_PAYER** consent (`POST /api/v1/patients/…b1/consents` as `reception`: `{"purpose":"BILLING_PAYER","lawfulBasis":"CONSENT","granted":true}`). The SHA gateway is a logging stub.

## 6. HR manager (`hr`): HR & Payroll add-on

1. **Gate closed.** With the add-on off, sign in as `hr`: the menu is empty. **API** `GET /api/v1/hr/employees` → **403**. Opening `/hr/employees` in the browser redirects home.
2. Activate it as `superadmin` (section 1, step 3) and sign in again: **Employees** appears.
3. **Add employee** (UI): number `E001`, name *Esther Employee*, hired on any past date, basic salary 80,000, *With allowances*, house allowance 15,000, a KRA PIN, bank code `01`, account `1234567890`, **Linked user ID** `00000000-0000-0000-0000-0000000000d5` (this links the `staff` login). Add `E002` *Daniel Mutua* without a user ID.
4. **Expected:** the list shows a masked PIN (last 3 characters only) and no bank account. A duplicate number → conflict message.
5. **Onboarding:** click an employee's name → **Onboarding checklist** shows the default items with a progress count. Tick one → it records who and when, and the button disables. As `auditor` the checklist is read only.
6. **Assets** (menu): register tag `LT-001`, category *LAPTOP*, description *Laptop*; **Assign** it to an active employee → it shows as assigned and appears in that employee's *Assets held*. Assigning the same asset again is refused (one custodian at a time).
7. **Offboarding:** on the employee page, **Start offboarding**, then **Complete exit** (confirm) while the laptop is still assigned → the server's *assets outstanding* message. **Return** it on the Assets page and complete again → EXITED. (Do this with a spare employee, not `E001`, or payroll will skip them.)
8. **Expected:** as `payprep`, `POST /api/v1/hr/employees` → 403 (HR only).

## 7. Payroll: preparer (`payprep`) and approver (`finance`)

Needs section 6 steps 2–3 done (two employees with bank details).

1. Sign in as `payprep` → **Payroll**. The rule set shows **Not verified** and says it is waiting for the platform administrator. **Create batch** for the current month → error: no verified rule set.
2. Verification is a **platform** action: statutory rules are shared by every facility, so only `superadmin` can do it, and it has **no screen yet**. **API** as `superadmin`: `POST /api/v1/payroll/rule-sets/{id}/attest` with `{"evidence": "Checked against KRA, NSSF, SHA notices <date>"}` (id from `GET /api/v1/payroll/rule-sets` as `payprep`). Expected: `finance` or `payprep` doing the same call → **403**; a second attest of the same set → **409**. *These seeded figures are placeholders: check them against current notices before attesting anything real.*
3. As `payprep`: **Create batch** → the workbench opens in **DRAFT** with one line per employee. Check a line by hand: gross = basic + allowances (With profile) or basic only (Without profile); net = gross − PAYE − NSSF − SHIF − AHL.
4. **Lock & generate bank file** → a SHA-256 appears; **Download bank file** → the CSV (one row per employee). **Submit for approval** → PENDING_APPROVAL.
5. **Maker-checker.** Still as `payprep`: there is no Approve button (and the note says someone else must approve). **API** as `payprep` `POST …/approve` → **403**.
6. As `finance`: **Approve** → SIGNED_APPROVED → **Mark as sent to bank** → SENT_TO_BANK_AWAITING_DISBURSEMENT. (Approval also queues one idempotent summary journal; the dev adapter just logs it every minute.)
7. **Bank results** (entered by hand): set `E001` = *Settled* ref `BK-1`; `E002` = *Failed* ref `BK-2`, reason "Invalid account" → **Submit bank results** → status **PARTIALLY_DISBURSED**. Submit the same results again → no duplicates, no error.
8. **Payslips:**
   - `E001` (settled): **Release** works.
   - `E002` (failed): `payprep` sees *After settlement*; `finance` sees **Override…** and must give a reason of 10+ characters. The override is audited.
9. **Failed line retry:** as `payprep`, on `E002` → **Fix bank details** (new code and account) → **Create retry batch for failed lines** → a new batch with **only E002**. Click create again → the same batch (idempotent). It must go through lock → submit → approve (by `finance`) → send → results.
   - Mark `E002` *Settled* `BK-3` → the retry batch becomes **DISBURSED**.
   - **Double-pay check:** a second retry for the original batch → "nothing to retry". Try to mark `E001` settled again in another batch for the same month → refused.
10. **Expected:** a second *original* batch for the same month → conflict. Returning a batch to draft needs a reason from `finance`, and `payprep` can't do it.

## 8. Employee (`staff`): own payslips

1. After 7.8 releases `E001`'s payslip: sign in as `staff` → **My payslips** → the month appears with gross, PAYE, NSSF, SHIF, housing levy and net.
2. **Expected:** nothing for an unreleased payslip; no access to **Employees** or **Payroll**. **API** `GET /api/v1/payroll/batches` → 403. `GET /api/v1/hr/employees/{E001 id}/p9a?year=<year>` → the P9A card for yourself (JSON; PDF not built). For `E002`'s id → 403.
3. If `staff` isn't linked to an employee: "No employee record is linked to your account."

## 9. Auditor (`auditor`): read-only

1. Sign in → **Employees** and **Payroll** are visible. Open a batch: no action buttons appear (no Lock, Approve, Send, Retry, Verify).
2. An employee page shows the checklist and assets held read only, and the **Assets** page lists equipment with no register, assign or return controls. **API** any `POST` on payroll as `auditor` → 403. The audit log itself is admin-only (`/audit` redirects home; `GET /api/v1/audit` → 403).

## 10. Other facility and break-glass (`nurse2`)

1. Sign in as `nurse2` (Sub-County Clinic). **API** `GET /api/v1/maternal/patients/…b1/episodes` → **403** (different facility). The denial itself is recorded in the audit log.
2. Menu → **Emergency access**: patient ID `00000000-0000-0000-0000-0000000000b1`, reason "Emergency transfer, mother unconscious, needs history" (20 to 1000 characters; the counter shows progress) → a time-limited grant (30 minutes) with its expiry and links to the record.
3. Repeat step 1 → **200**. As `admin`, **Audit log** with *Break-glass only* shows the activation and the access, flagged with icon and text. As `admin` of the **same facility as the person who broke the glass**, **Emergency access** lists the request under the pending review list; **Mark reviewed** clears it. Admin-only. An admin of another facility does not see it, and `GET`/`POST` on its id → **404**. Nobody can review their own emergency access (→ **403**).
4. After the grant expires, access is denied again.

## 11. Security checklist (any role)

- No token: any `/api/v1/*` call → 401 (except login, and the public docs).
- A tampered or expired access token → 401; the UI silently refreshes once, then sends you to sign in.
- Five wrong passwords → locked (login rejected even with the right password).
- Bank accounts and PINs never appear in any list response (check the browser's Network tab).
- Switching the add-on off as `superadmin` (1.4) immediately returns 403 for HR and payroll API calls, regardless of role.
- Sign out sends the refresh token to the server first, then clears the browser. Afterwards `POST /api/v1/auth/refresh` with that token → **401**. Logout never needs an access token and always answers **204**, even for an unknown token.
- A refresh token works once. Replaying an already used one → **401** and every other live session of that user is revoked too.
- The server refuses to start outside the `dev`, `test` and `local` profiles unless `HMS_JWT_SECRET` (at least 32 characters), `HMS_DATA_KEY` and `HMS_BLIND_INDEX_KEY` (each base64 of 32 random bytes) are set. The public development keys are only accepted under those profiles.
- Payroll CSV safety: bank code must be 2 to 10 capital letters or digits, account 5 to 34 letters or digits; anything else → **422**. The bank file quotes any field that holds a comma, quote or line break.
- Wards belong to a facility: opening an encounter with, admitting into, or listing free beds of another facility's ward → **404**.
- Line managers see checklists and custody only for their direct reports; HR managers and auditors see the whole facility.
- Billing: reusing an `Idempotency-Key` for a different invoice or payer → **409 idempotency-mismatch**; a payer response for another facility's claim → **404**.
- Symptom escalations: the `Idempotency-Key` is scoped to the patient, and a clash with a different patient → **409 idempotency-mismatch**.
- The audit log is append-only: an `UPDATE` or `DELETE` on `audit_event` in the database is rejected by a trigger.

## 12. Automated checks

```bash
cd BE && ./mvnw test          # 43 tests: rules, encryption, module boundaries, eTIMS back-off, and 19 integration tests on real PostgreSQL (Docker must be running)
cd FE && npx ng build         # compile check (no frontend tests yet)
```

The integration tests cover: unauthenticated access, lockout, the HR add-on gate (off → on), the full payroll flow (verify, maker-checker, partial failure, fix, retry, no double-pay, masking), the eTIMS outage and recovery, rejection and manual reconciliation, and audit access control.
The duty roster, patient self-booking, My patients, logout and refresh-token replay, bank-detail validation, rule-set attestation by `superadmin` only, cross-facility wards and cross-facility break-glass review are covered too. **Not covered by automated tests:** appointment conflicts for staff booking, the maternal flows in sections 3 and 4, DSAR, onboarding/assets, the line-manager scoping, the billing and escalation idempotency mismatches, and every frontend screen (the frontend has only been compiled, never driven in a browser).

## 13. Look and feel: palette, footer, clickable rows

1. Click the palette tab on the right edge (any role, any page). A dialog offers six **accent** colours (teal, ocean, emerald, violet, rose, graphite) and six **sidebar** styles (soft, midnight, teal, forest, plum, graphite). Pick one: buttons, focus rings and the active menu item change at once. **Use matching sidebar** pairs each accent with its own sidebar; **Reset** returns to teal/soft. The same dialog has a **Mode** section (Light, Dark, System), and a sun/moon button next to Sign out (and in the top bar on a phone) flips between light and dark. The choice is remembered on this device, and *System* follows the operating system. Check that tables, forms, the sidebar and the login page all stay readable in dark.
2. Reload the page: the choice is remembered (stored in this browser only).
3. Every page ends with a footer ("Every access to a patient record is audited.").
4. Hover a row or card that opens something (patients, batches, employees, arrived appointments): it tints and shows a pointer; Enter also opens it from the keyboard (Tab to focus the row). Disabled buttons show a not-allowed cursor. Break-glass keeps two **Open** buttons because they go to two different places.
5. After sign-in, **Dashboard** is the highlighted menu item and the page you land on; it stays highlighted only on the home page, not on other pages.

## Known gaps while testing

- The ward queue is empty until an encounter is opened (section 2, step 2).
- Rule-set attestation has no screen (API only, `superadmin`).
- The duty roster is weekly shifts and days off only: no swaps, leave approval or overtime.
- The eTIMS retry back-off starts at 30 seconds and the worker runs on a schedule (`hms.billing.etims.retry-cron`); use **Retry due documents now** to speed it up, but it only attempts documents whose retry time has come.
- All regulatory figures (PAYE, NSSF, SHIF, housing levy, eTIMS tax classes) and clinical thresholds are unverified placeholders.
