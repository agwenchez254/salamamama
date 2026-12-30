# Patient flow: admission, discharge and return visits

How a patient moves through UzimaLedger from first registration to discharge, and what happens on every later visit. Everything here is traced to the backend code. Where something is not built, it says so.

Base URL in development: `http://localhost:5000/api/v1`. Seeded users and the password are in [E2E-TESTING.md](E2E-TESTING.md).

---

## 1. The ideas to hold on to

| Term | Meaning in this system |
|---|---|
| **Patient** | One permanent record per person (MRN). Created once, reused forever. |
| **Encounter** | One visit. Every visit, first or fiftieth, is a new encounter on the same patient. |
| **Encounter class** | `OPD` (walk-in or outpatient), `EMERGENCY`, or `IPD` (admitted to a bed). |
| **Encounter status** | `ARRIVED` -> `TRIAGED` -> `IN_PROGRESS` -> `FINISHED` (or `CANCELLED`). |
| **Admission** | Not a separate record. It is an encounter that has been given a ward and bed and turned into `IPD`. |
| **Discharge** | Closing the encounter (`FINISHED`). The bed is freed in the same step. |
| **Appointment** | A booked future slot. Independent of encounters (see section 6). |

An encounter is "active" while it is `ARRIVED`, `TRIAGED` or `IN_PROGRESS`. Only active encounters can be triaged, started, admitted or closed.

```mermaid
stateDiagram-v2
    [*] --> ARRIVED: check-in (reception)
    ARRIVED --> TRIAGED: triage (priority 1-5)
    TRIAGED --> TRIAGED: re-triage
    ARRIVED --> IN_PROGRESS: start seeing
    TRIAGED --> IN_PROGRESS: start seeing
    ARRIVED --> ARRIVED: admit to bed (becomes IPD)
    TRIAGED --> TRIAGED: admit to bed (becomes IPD)
    IN_PROGRESS --> IN_PROGRESS: admit to bed (becomes IPD)
    ARRIVED --> FINISHED: close
    TRIAGED --> FINISHED: close
    IN_PROGRESS --> FINISHED: close / discharge
    FINISHED --> [*]
```

---

## 2. Journey at a glance

```mermaid
flowchart LR
    A[Register patient<br/>once] --> B[Record consent]
    B --> C[Check in<br/>opens encounter]
    C --> D[Triage]
    D --> E[Start seeing]
    E --> F{Needs a bed?}
    F -- no --> H[Close visit]
    F -- yes --> G[Admit to bed<br/>IPD]
    G --> I[Care in ward]
    I --> H
    H --> J[Draft invoice<br/>opened automatically]
    J --> K[Issue invoice]
    K --> L[eTIMS fiscalization<br/>in background]
    K --> M[Pay]
    H --> N[Follow-up booked]
    N --> C
```

---

## 3. First visit (new patient)

### 3.1 Register, once
**Who:** Receptionist (also OB/GYN, midwife, nurse).
**Screen:** Patients -> Register patient. **API:** `POST /patients`.

- National ID is checked for duplicates. A match returns `409 duplicate-patient` naming the existing MRN. Open that record instead of creating a second one.
- National ID and other identifiers are encrypted at rest. The patient GET returns the national ID masked.
- The new record lands on the patient page with `?new=1`, which prompts for consent and check-in.

### 3.2 Record consent
**Screen:** patient page -> Consent. **API:** `POST /patients/{id}/consents`, `GET /patients/{id}/consents`.

- Purpose and lawful basis are recorded per consent. Consent can be withdrawn later.
- Sharing with a health information exchange or for research with `CONSENT` as the basis requires a named recipient.

### 3.3 Check in (opens the visit)
**Screen:** patient page -> Check in. **API:** `POST /encounters`.

| Field | Notes |
|---|---|
| `encounterClass` | `OPD`, `EMERGENCY` or `IPD`. |
| `wardId` | Optional at check-in. |
| `priority` | 1 (immediate) to 5 (non-urgent). Default 3. **Emergency visits are capped at 2**, so an emergency can never queue below "very urgent". |
| `chiefComplaint` | Reason for visit, up to 500 characters. |

The encounter starts as `ARRIVED` and appears in the ward queue.

### 3.4 Triage
**Who:** Nurse, midwife, OB/GYN. **Screen:** Ward queue -> Triage. **API:** `POST /encounters/{id}/triage` with `{ "priority": 1-5 }`.

- Allowed from `ARRIVED` or `TRIAGED`, so priority can be revised until treatment starts.
- Triage records a priority only. It does not store vitals. Record blood pressure and other readings through the maternal observation endpoints (section 7).

### 3.5 Start seeing the patient
**Screen:** Ward queue -> Start. **API:** `POST /encounters/{id}/start`.

Moves to `IN_PROGRESS` and records the clinician as the practitioner. Triage is not mandatory first: `start` works from `ARRIVED` too.

The queue (`GET /encounters/queue`) is ordered by priority, then arrival time, and shows wait minutes.

### 3.6 Outcome: treat and release, or admit
After assessment there are two routes.

**A. Treated as an outpatient.** Go straight to discharge (section 5).

**B. Needs a bed.** Go to admission (section 4).

---

## 4. Admission to a ward bed

**Who:** Nurse, midwife, OB/GYN. **API:** three calls.

1. `GET /wards` lists wards for the user's facility.
2. `GET /wards/{wardId}/free-beds` lists beds with no active encounter.
3. `POST /encounters/{id}/admit` with `{ "wardId": "...", "bedId": "..." }`.

What the server does:

- Requires the encounter to be active.
- Rejects a bed that is not in the chosen ward (`400 bed-ward-mismatch`).
- Changes the encounter class to `IPD` and sets ward and bed.
- A database rule allows one active encounter per bed. If two clinicians pick the same bed at the same moment, the second gets `409`. Reload free beds and choose again.

An admitted patient stays `IN_PROGRESS` (or whatever status they had). Admission does not change the status; the class and bed are what change.

> **Screen:** Ward queue, **Admit** on the patient's row. Pick a ward, then one of its free beds, then **Admit to bed**. If a colleague takes the bed first, the screen explains and reloads the free beds.

---

## 5. Discharge

**Who:** Nurse, midwife, OB/GYN. **API:** `POST /encounters/{id}/close`.

This one call is the discharge for both outpatients and inpatients. The server:

1. Requires the encounter to be active (`409 bad-state` if already closed, so a double click is safe).
2. Sets status `FINISHED` and stamps `endedAt`.
3. Clears the bed, so it appears in free beds immediately.
4. Publishes an `EncounterClosed` event through the outbox.

**Closing never waits on billing.** The clinician is released at once. Billing reacts to the event afterwards, and a billing failure is retried without affecting the ward.

> **Screen:** Ward queue, **Discharge** on the patient's row, then confirm. It cannot be undone.
>
> **Not built:** the system has no discharge summary, discharge medication list or patient instructions document. "Discharge" today means the encounter is closed and the bed is freed.

### 5.1 What happens after discharge: billing

```mermaid
sequenceDiagram
    participant C as Clinician
    participant E as Encounter
    participant B as Billing
    participant F as Fiscal (eTIMS)
    C->>E: close
    E-->>C: FINISHED (immediate)
    E--)B: EncounterClosed (async)
    B->>B: open empty DRAFT invoice (idempotent per encounter)
    Note over B: Billing officer adds lines
    B->>B: issue invoice
    B--)F: queue fiscal document
    F->>F: send to KRA, retry on failure
    B->>B: record payment
```

| Step | API | Who |
|---|---|---|
| Draft opens by itself | (event) | system |
| Add or change lines | `PUT /billing/invoices/{id}/lines` | Billing |
| Issue | `POST /billing/invoices/{id}/issue` | Billing |
| Pay | `POST /billing/invoices/{id}/pay` | Billing |
| Void, or credit note and write-off | `POST .../void`, `POST .../adjustments` | Billing |
| Claim to SHA or payer | `POST /billing/invoices/{id}/claims`, then `POST /billing/claims/{id}/status` | Billing |
| Fiscal queue | `GET /fiscal/documents`, `POST /fiscal/documents/{id}/reconcile` | Billing / admin |

- The draft is keyed per encounter, so a retried event never creates two invoices.
- Issuing hands the invoice to the eTIMS queue and returns straight away. If KRA is down, documents wait and retry automatically; nothing is sent twice.
- All of this needs the eTIMS module switched on for the facility. The core invoice works without it.
- **UI:** Invoices and eTIMS queue screens exist, including issue and pay.

---

## 6. Subsequent visits

A returning patient is never re-registered. A new visit is a new encounter on the same patient.

### 6.1 Walk-in return
1. Search the patient (`GET /patients?q=` by name, MRN or national ID).
2. Open the record and **Check in** again (`POST /encounters`).
3. Triage, start, admit if needed, close. Same as sections 3 to 5.

Each visit gets its own encounter, its own queue entry and its own draft invoice. Old encounters stay as history and are not reopened.

### 6.2 Booked follow-up (appointments)
**API:** `/appointments`. Roles: Receptionist, OB/GYN, midwife, nurse.

| Action | Call |
|---|---|
| Book | `POST /appointments` (patient, practitioner, type, start, end, reason) |
| Reschedule | `POST /appointments/{id}/reschedule` |
| Check in | `POST /appointments/{id}/check-in` |
| Complete | `POST /appointments/{id}/complete` |
| Cancel / no-show | `POST .../cancel`, `POST .../no-show` |
| List | `GET /appointments?from=&to=&practitionerId=&patientId=` |

- Types: `ANC`, `PNC`, `OPD`, `FOLLOW_UP`.
- Status: `BOOKED` -> `CHECKED_IN` -> `COMPLETED`, or `CANCELLED` / `NO_SHOW`.
- Double booking is refused (`409 slot-conflict`) for both the practitioner and the patient.

> **Screen:** Appointments (menu). Book with a patient search and a clinician list, then mark **Arrived**, **Complete**, **No-show** or **Cancel**, or **Reschedule**.
>
### 6.2a Booking by the patient, against the duty roster
A mother with a portal account books her own visit: **Book appointment** (role `PATIENT_MOTHER`).

1. She picks a date. Only clinicians **on duty** that day are offered (weekly shifts minus days off, set by an administrator on **Duty roster**).
2. She picks a clinician. Only **free** slots are offered (booked times are removed).
3. She picks type and reason and books. The same double-booking rules apply (`409 slot-conflict`). She can cancel her own booked visits, once, and only her own.

**API:** `GET /roster/on-duty?date=`, `GET /roster/slots?practitionerId=&date=`, `POST /my/appointments`, `GET /my/appointments`, `POST /my/appointments/{id}/cancel`. Times use the facility zone (`hms.roster.zone`, default `Africa/Nairobi`).
Booking by staff on the Appointments screen is **not** limited to roster hours; only patient self-booking is.

### 6.2b What the clinician sees: My patients
Nurses, midwives and OB/GYNs have **My patients**: a schedule for today (their shift plus booked visits), then tabs **Today**, **Upcoming** and **Previously attended** (patients they handled). The list is searchable by name as they type, and a whole row opens the patient. Clinicians only see patients of their own facility, booked with them or handled by them.

> **Important:** marking an appointment as arrived only changes the appointment's status. **It does not open an encounter.** On the day, reception still checks the patient in (the **Open visit** button on an arrived appointment goes to the patient page) so they join the ward queue. The two records are not linked automatically.

### 6.3 Seeing a patient's history
There is no single "visit history" endpoint that lists past encounters yet. Today history is assembled from:

- Invoices per patient: `GET /billing/patients/{patientId}/invoices`. Each invoice carries its encounter.
- Appointments: `GET /appointments?patientId=...`.
- Maternal timeline for pregnancy patients: `GET /maternal/episodes/{id}/timeline`.
- FHIR read of one encounter: `GET /fhir/Encounter/{id}`.

A "patient encounter history" list endpoint and screen is the obvious next piece of work.

### 6.4 Care at another facility
Records are scoped to the user's facility. A clinician at a different facility can open a record only through break-glass: `POST /break-glass` with a stated reason. Every such access is flagged and reviewed (`GET /break-glass/pending-review`, `POST /break-glass/{id}/review`). Reads and writes are all recorded in the append-only audit log.

---

## 7. Maternal patients (SalamaMama add-on)

For pregnant and postpartum patients the same encounter flow applies, with a maternal episode running alongside it across many visits. Needs the SalamaMama module on for the facility.

```mermaid
flowchart LR
    S[Open episode] --> A1[ANC visits<br/>scheduled]
    A1 --> A2[Complete each ANC visit<br/>BP and EPDS readings]
    A2 --> D[Record delivery<br/>episode: DELIVERED]
    D --> P[Postpartum visits<br/>scheduled]
    P --> P2[Complete visits]
    P2 --> X[Episode CLOSED]
    A2 -. alert .-> E[Escalation]
    P2 -. alert .-> E
    E --> R[Acknowledge, start, resolve<br/>optional referral]
```

| Step | API |
|---|---|
| Open an episode | `POST /maternal/episodes` |
| Risk flags | `POST /maternal/episodes/{id}/risk-flags` |
| ANC visits | `GET /maternal/episodes/{id}/anc-visits`, `POST .../anc-visits/{visitId}/complete` |
| Blood pressure | `POST /maternal/patients/{id}/observations/blood-pressure` |
| Mood screening | `POST /maternal/episodes/{id}/epds` |
| Delivery | `POST /maternal/episodes/{id}/delivery` |
| Postpartum visits | `GET .../postpartum-visits`, `POST /maternal/postpartum-visits/{id}/complete` |
| Escalations | `GET /maternal/escalations`, then `acknowledge`, `start`, `resolve` |
| Referrals | `POST /maternal/referrals`, `POST /maternal/referrals/{id}/status` |
| Immunizations | `GET /maternal/patients/{id}/immunizations`, `POST /maternal/immunizations/{id}/administer` |

- A severe-range blood pressure raises an escalation automatically, showing the rule that fired.
- Corrections never overwrite: use `.../correct` or `.../entered-in-error`, which add a new entry.
- Episode states: `ACTIVE` -> `DELIVERED` -> `CLOSED`, or `ACTIVE` -> `TERMINATED` -> `CLOSED`. The episode closes after the last postpartum visit.
- **Screens:** the Mothers workspace has tabs for the timeline, antenatal visits, blood pressure, mood screening, delivery and postpartum, **Immunizations** (the mother's and each live baby's, with lot number on administration) and **Referrals** (create, schedule, mark attended, declined or cancelled). Escalations has its own queue.
- Recording a delivery registers each live newborn as a separate patient with a starter vaccine schedule, so a baby's vaccines appear under that baby in the Immunizations tab.

---

## 8. Who does what

| Step | Receptionist | Nurse / midwife | OB/GYN | Billing | Admin |
|---|:-:|:-:|:-:|:-:|:-:|
| Register, consent, check in | yes | yes | yes | | |
| Triage, start, admit, close | | yes | yes | | |
| Book and manage appointments | yes | yes | yes | | |
| See own booked and past patients (My patients) | | yes | yes | | |
| Set the duty roster | | | | | yes |
| Book own visit (mother) | | | | | |
| Invoices, claims, payment | | | | yes | |
| eTIMS queue and outage | | | | yes | yes |
| Audit log | | | | | yes |

The `SUPER_ADMIN` platform role switches modules per facility, verifies the statutory payroll rule sets (they apply to every facility), and has no clinical, billing or HR access. Mothers (`PATIENT_MOTHER`) book and cancel only their own visits.

---

## 9. Rules the system enforces

- One person, one patient record: duplicate national IDs are refused.
- Emergency priority is never worse than 2.
- Only active encounters can change state; closing twice is refused, not repeated.
- A bed holds one active encounter at a time.
- Discharge never depends on billing or KRA.
- One invoice per encounter, even if the event is delivered twice.
- Modules a facility has not bought are hidden in the menu and refused by the server.
- Every access is audited, and the audit log cannot be edited or deleted.
- A patient can only be booked against a clinician who is on duty and a slot that is free; she can only act on her own appointments.
- A ward and its beds belong to one facility: another facility's ward reads as not found when opening a visit, admitting or listing free beds.
- Emergency (break-glass) reviews stay inside the facility of the person who used it, and nobody reviews their own.
- Sessions: a refresh token works once; replaying it ends every session of that user. Sign-out revokes it on the server.
- Idempotency keys cannot be reused for a different invoice, payer or patient (`409 idempotency-mismatch`).

---

## 10. Other screens in this area

| Need | Where |
|---|---|
| A mother checking her own care | **My care** (role `PATIENT_MOTHER`): due date, next visit, vaccines, danger signs. **Book appointment** lets her book and cancel visits. The home page shows no facility plan to her. |
| Who is on duty | **Duty roster**: administrators edit weekly shifts and days off, other staff read. |
| Open a record outside your facility | **Emergency access**: state a reason of at least 20 characters. An administrator reviews each request. |
| See who accessed what | **Audit log** (administrators): filter by patient, user, break-glass only and dates. |

## 11. Known gaps in this flow

- No discharge summary, discharge medications or patient instructions.
- No endpoint or screen listing a patient's past encounters (history is pieced together from invoices, appointments and the maternal timeline).
- Appointment check-in does not open an encounter.
- Triage stores priority only, not vitals.
- No transfer between beds or wards (admitting again is the closest workaround and is untested for that use).
- A mother can book and cancel but not reschedule, and cannot message her clinic.
- The roster has weekly shifts and days off only (no swaps or leave approval), and staff booking ignores it.
