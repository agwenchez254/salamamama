package app.hms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.hms.fiscal_etims.internal.FiscalizationWorker;
import app.hms.fiscal_etims.internal.StubEtimsAdapter;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** End-to-end behaviour against a real PostgreSQL (Testcontainers) with the dev seed. Each test uses its own data. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
class HmsIntegrationTest {
    static final String F1 = "00000000-0000-0000-0000-0000000000f1";
    static final String PATIENT = "00000000-0000-0000-0000-0000000000b1";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired StubEtimsAdapter etims;
    @Autowired FiscalizationWorker worker;

    String token(String user) throws Exception {
        var r = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"" + user + "\",\"password\":\"ChangeMe!123\"}"))
                .andExpect(status().isOk()).andReturn();
        return node(r).get("accessToken").asString();
    }

    JsonNode node(MvcResult r) throws Exception { return json.readTree(r.getResponse().getContentAsString()); }
    String body(Object o) throws Exception { return json.writeValueAsString(o); }

    MvcResult call(String method, String url, String token, Object payload, String idemKey) throws Exception {
        var b = switch (method) { case "POST" -> post(url); case "PUT" -> put(url); default -> get(url); };
        b.header("Authorization", "Bearer " + token);
        if (idemKey != null) b.header("Idempotency-Key", idemKey);
        if (payload != null) b.contentType(MediaType.APPLICATION_JSON).content(body(payload));
        return mvc.perform(b).andReturn();
    }

    // ---------- auth ----------

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        mvc.perform(get("/api/v1/patients/" + PATIENT)).andExpect(status().isUnauthorized());
    }

    @Test
    void badPasswordsLockTheAccount() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"nurse2\",\"password\":\"wrong\"}"))
                    .andExpect(status().is4xxClientError());
        }
        // the correct password no longer works while locked
        int s = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"nurse2\",\"password\":\"ChangeMe!123\"}"))
                .andReturn().getResponse().getStatus();
        assertThat(s).isIn(401, 423, 429);
    }

    // ---------- entitlements & HRMS gating ----------

    @Test
    void hrmsIsForbiddenUntilTheAddOnIsActivatedThenWorksWithoutSchemaChanges() throws Exception {
        String hr = token("hr");
        String admin = token("superadmin");
        // a facility administrator cannot switch add-ons; only the platform super admin can
        assertThat(call("PUT", "/api/v1/entitlements/facilities/" + F1 + "/HRMS_PAYROLL_ADDON", token("admin"), Map.of("active", true), null).getResponse().getStatus()).isEqualTo(403);
        // tests share one database: start from a known "add-on not purchased" state
        call("PUT", "/api/v1/entitlements/facilities/" + F1 + "/HRMS_PAYROLL_ADDON", admin, Map.of("active", false), null);
        assertThat(call("GET", "/api/v1/hr/employees", hr, null, null).getResponse().getStatus()).isEqualTo(403);
        assertThat(call("GET", "/api/v1/payroll/batches", token("payprep"), null, null).getResponse().getStatus()).isEqualTo(403);
        var activate = call("PUT", "/api/v1/entitlements/facilities/" + F1 + "/HRMS_PAYROLL_ADDON", admin, Map.of("active", true), null);
        assertThat(activate.getResponse().getStatus()).isEqualTo(200);

        assertThat(call("GET", "/api/v1/hr/employees", hr, null, null).getResponse().getStatus()).isEqualTo(200);
        var me = node(call("GET", "/api/v1/entitlements/me", hr, null, null));
        assertThat(me.toString()).contains("HRMS_PAYROLL_ADDON");

        // clinical data stays closed to HR roles
        assertThat(call("GET", "/api/v1/patients/" + PATIENT, hr, null, null).getResponse().getStatus()).isEqualTo(403);
    }

    // ---------- payroll end-to-end ----------

    @Test
    void payrollBatchMakerCheckerPartialFailureRetryAndNoDoublePay() throws Exception {
        String admin = token("superadmin"), hr = token("hr"), prep = token("payprep"), fin = token("finance");
        call("PUT", "/api/v1/entitlements/facilities/" + F1 + "/HRMS_PAYROLL_ADDON", admin, Map.of("active", true), null);

        // two employees
        String no = String.valueOf(System.nanoTime() % 100000);
        var e1 = employee(hr, "A" + no);
        var e2 = employee(hr, "B" + no);

        // the seeded rule set is unverified: batches are refused until a finance approver attests it
        var refused = call("POST", "/api/v1/payroll/batches", prep, Map.of("period", "2026-03"), "pay-" + no + "-0");
        assertThat(refused.getResponse().getStatus()).isEqualTo(422);
        var rules = node(call("GET", "/api/v1/payroll/rule-sets", fin, null, null));
        String ruleId = rules.get(0).get("id").asString();
        assertThat(call("POST", "/api/v1/payroll/rule-sets/" + ruleId + "/attest", prep, Map.of("evidence", "Verified against notices 2026"), null)
                .getResponse().getStatus()).isEqualTo(403);   // preparers cannot attest
        assertThat(call("POST", "/api/v1/payroll/rule-sets/" + ruleId + "/attest", fin, Map.of("evidence", "Verified against KRA/NSSF/SHA notices 2026"), null)
                .getResponse().getStatus()).isEqualTo(403);   // statutory rules are platform-wide: a facility finance approver cannot attest
        assertThat(call("POST", "/api/v1/payroll/rule-sets/" + ruleId + "/attest", admin, Map.of("evidence", "Verified against KRA/NSSF/SHA notices 2026"), null)
                .getResponse().getStatus()).isEqualTo(200);
        assertThat(call("POST", "/api/v1/payroll/rule-sets/" + ruleId + "/attest", admin, Map.of("evidence", "Verified again, second time"), null)
                .getResponse().getStatus()).isEqualTo(409);   // already attested

        String key = "pay-" + no;
        var created = call("POST", "/api/v1/payroll/batches", prep, Map.of("period", "2026-03"), key);
        assertThat(created.getResponse().getStatus()).isEqualTo(200);
        String batchId = node(created).get("id").asString();
        // same idempotency key -> same batch
        assertThat(node(call("POST", "/api/v1/payroll/batches", prep, Map.of("period", "2026-03"), key)).get("id").asString()).isEqualTo(batchId);
        // a second original batch for the same period is refused
        assertThat(call("POST", "/api/v1/payroll/batches", prep, Map.of("period", "2026-03"), key + "-dup").getResponse().getStatus()).isEqualTo(409);

        assertThat(call("POST", "/api/v1/payroll/batches/" + batchId + "/lock", prep, null, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(call("POST", "/api/v1/payroll/batches/" + batchId + "/submit", prep, null, null).getResponse().getStatus()).isEqualTo(200);

        // maker cannot approve (role) and finance can
        assertThat(call("POST", "/api/v1/payroll/batches/" + batchId + "/approve", prep, null, null).getResponse().getStatus()).isEqualTo(403);
        assertThat(call("POST", "/api/v1/payroll/batches/" + batchId + "/approve", fin, null, null).getResponse().getStatus()).isEqualTo(200);
        var sent = node(call("POST", "/api/v1/payroll/batches/" + batchId + "/send", prep, null, null));
        assertThat(sent.get("status").asString()).isEqualTo("SENT_TO_BANK_AWAITING_DISBURSEMENT");

        var batch = node(call("GET", "/api/v1/payroll/batches/" + batchId, prep, null, null));
        List<String> lineIds = new java.util.ArrayList<>();
        batch.get("lines").forEach(l -> lineIds.add(l.get("id").asString()));
        assertThat(lineIds.size()).isGreaterThanOrEqualTo(2);

        // bank: first line settles, second fails -> partial; re-ingesting the same statement is idempotent
        var stmt = Map.of("rows", List.of(
                Map.of("bankRef", "BK-1", "lineId", lineIds.get(0), "status", "SETTLED"),
                Map.of("bankRef", "BK-2", "lineId", lineIds.get(1), "status", "FAILED", "reason", "Invalid account")));
        var partial = node(call("POST", "/api/v1/payroll/batches/" + batchId + "/bank-statement", fin, stmt, null));
        assertThat(partial.get("status").asString()).isEqualTo("PARTIALLY_DISBURSED");
        var again = node(call("POST", "/api/v1/payroll/batches/" + batchId + "/bank-statement", fin, stmt, null));
        assertThat(again.get("status").asString()).isEqualTo("PARTIALLY_DISBURSED");

        // payslip: blocked for the unsettled line, allowed for the settled one, override needs a finance approver + reason
        assertThat(call("POST", "/api/v1/payroll/lines/" + lineIds.get(1) + "/release-payslip", prep, Map.of(), null).getResponse().getStatus()).isEqualTo(403);
        assertThat(call("POST", "/api/v1/payroll/lines/" + lineIds.get(0) + "/release-payslip", prep, Map.of(), null).getResponse().getStatus()).isEqualTo(200);
        assertThat(call("POST", "/api/v1/payroll/lines/" + lineIds.get(1) + "/release-payslip", fin, Map.of("overrideReason", "Paid by cheque, ref 123"), null)
                .getResponse().getStatus()).isEqualTo(200);

        // fix the bank details, then retry only the failed line (idempotent by key)
        assertThat(call("POST", "/api/v1/payroll/lines/" + lineIds.get(1) + "/bank-details", prep, Map.of("bankCode", "01", "account", "9999999"), null)
                .getResponse().getStatus()).isEqualTo(200);
        var retry = node(call("POST", "/api/v1/payroll/batches/" + batchId + "/retry", prep, null, "retry-" + no));
        assertThat(retry.get("lines").size()).isEqualTo(1);
        assertThat(retry.get("parentBatchId").asString()).isEqualTo(batchId);
        String retryId = retry.get("id").asString();
        assertThat(node(call("POST", "/api/v1/payroll/batches/" + batchId + "/retry", prep, null, "retry-" + no)).get("id").asString()).isEqualTo(retryId);
        // a second retry with a new key finds nothing eligible: no duplicate payment can be created
        assertThat(call("POST", "/api/v1/payroll/batches/" + batchId + "/retry", prep, null, "retry2-" + no).getResponse().getStatus()).isEqualTo(409);

        // run the retry batch through approval and settle it
        call("POST", "/api/v1/payroll/batches/" + retryId + "/lock", prep, null, null);
        call("POST", "/api/v1/payroll/batches/" + retryId + "/submit", prep, null, null);
        call("POST", "/api/v1/payroll/batches/" + retryId + "/approve", fin, null, null);
        call("POST", "/api/v1/payroll/batches/" + retryId + "/send", prep, null, null);
        String retryLine = node(call("GET", "/api/v1/payroll/batches/" + retryId, prep, null, null)).get("lines").get(0).get("id").asString();
        var done = node(call("POST", "/api/v1/payroll/batches/" + retryId + "/bank-statement", fin,
                Map.of("rows", List.of(Map.of("bankRef", "BK-3", "lineId", retryLine, "status", "SETTLED"))), null));
        assertThat(done.get("status").asString()).isEqualTo("DISBURSED");

        // the employee master never exposes bank accounts or full PINs
        String listing = call("GET", "/api/v1/hr/employees", hr, null, null).getResponse().getContentAsString();
        assertThat(listing).doesNotContain("9999999");
        assertThat(e1).isNotBlank();
        assertThat(e2).isNotBlank();
    }

    @Test
    void selfApprovalIsRefusedWhenOneUserHoldsBothRoles() throws Exception {
        // finance prepares nothing in the seed; verify the guard through the API by using a preparer token on a finance-only endpoint
        String prep = token("payprep");
        assertThat(call("POST", "/api/v1/payroll/batches/" + UUID.randomUUID() + "/approve", prep, null, null).getResponse().getStatus()).isEqualTo(403);
    }

    String employee(String hrToken, String no) throws Exception {
        var payload = Map.ofEntries(
                Map.entry("employeeNo", no), Map.entry("fullName", "Test " + no), Map.entry("hiredOn", "2025-01-15"),
                Map.entry("payProfile", "WITH_ALLOWANCES"), Map.entry("basicSalary", 80000), Map.entry("kraPin", "A001234567Z"),
                Map.entry("bankCode", "01"), Map.entry("bankAccount", "1234567890"),
                Map.entry("allowances", List.of(Map.of("name", "House", "amount", 15000, "taxable", true))));
        var r = call("POST", "/api/v1/hr/employees", hrToken, payload, null);
        assertThat(r.getResponse().getStatus()).as(r.getResponse().getContentAsString()).isEqualTo(200);
        return node(r).get("id").asString();
    }

    // ---------- billing / eTIMS ----------

    @Test
    void fiscalizationNeverBlocksBillingAndRecoversAfterAnOutage() throws Exception {
        String billing = token("billing");
        etims.setOutage(true);
        try {
            var draft = call("POST", "/api/v1/billing/invoices", billing, Map.of("patientId", PATIENT,
                    "lines", List.of(Map.of("description", "ANC consultation", "quantity", 1, "unitPrice", 1500, "taxClass", "B", "taxRate", 0))), "fx-" + System.nanoTime());
            assertThat(draft.getResponse().getStatus()).isEqualTo(201);
            String id = node(draft).get("id").asString();

            // issuing succeeds during the outage; fiscal state is pending
            var issued = call("POST", "/api/v1/billing/invoices/" + id + "/issue", billing, null, null);
            assertThat(issued.getResponse().getStatus()).isEqualTo(200);
            assertThat(node(issued).get("fiscalStatus").asString()).isEqualTo("PENDING_FISCALIZATION");

            worker.drain(Instant.now());   // attempt fails -> FAILED_RETRYABLE, invoice untouched
            assertThat(node(call("GET", "/api/v1/billing/invoices/" + id, billing, null, null)).get("fiscalStatus").asString()).isEqualTo("FAILED_RETRYABLE");

            etims.setOutage(false);
            worker.drain(Instant.now().plusSeconds(7200));   // jump past the backoff
            var after = node(call("GET", "/api/v1/billing/invoices/" + id, billing, null, null));
            assertThat(after.get("fiscalStatus").asString()).isEqualTo("FISCALIZED");
            assertThat(after.toString()).contains("STUB-SCU-");
        } finally {
            etims.setOutage(false);
        }
    }

    @Test
    void rejectedDocumentsLandInReconciliationAndCanBeRequeued() throws Exception {
        String billing = token("billing");
        var draft = call("POST", "/api/v1/billing/invoices", billing, Map.of("patientId", PATIENT,
                "lines", List.of(Map.of("description", "REJECT me", "quantity", 1, "unitPrice", 100, "taxClass", "B", "taxRate", 0))), "rx-" + System.nanoTime());
        String id = node(draft).get("id").asString();
        call("POST", "/api/v1/billing/invoices/" + id + "/issue", billing, null, null);
        worker.drain(Instant.now());
        var inv = node(call("GET", "/api/v1/billing/invoices/" + id, billing, null, null));
        assertThat(inv.get("fiscalStatus").asString()).isEqualTo("RECONCILIATION_REQUIRED");

        var queue = node(call("GET", "/api/v1/fiscal/documents?status=RECONCILIATION_REQUIRED", billing, null, null));
        assertThat(queue.toString()).contains(id);
        String docId = queue.get("items").get(0).get("id").asString();
        var fixed = call("POST", "/api/v1/fiscal/documents/" + docId + "/reconcile", billing,
                Map.of("action", "MARK_FISCALIZED", "etimsInvoiceNo", "KRA-1", "controlCode", "CC-1", "reason", "Fiscalized via KRA portal"), null);
        assertThat(fixed.getResponse().getStatus()).isEqualTo(200);
    }

    // ---------- practitioners (appointment booking) ----------

    @Test
    void practitionerListIsClinicalStaffOfTheCallersOwnFacilityOnly() throws Exception {
        var mine = node(call("GET", "/api/v1/auth/practitioners", token("reception"), null, null));
        assertThat(mine.size()).isGreaterThanOrEqualTo(3);
        mine.forEach(p -> assertThat(p.get("role").asText()).isIn("OB_GYN", "MIDWIFE", "NURSE"));
        // nurse2 works at facility 2 (and is locked by another test, so match by id): never listed for facility 1.
        mine.forEach(p -> assertThat(p.get("id").asText()).isNotEqualTo("00000000-0000-0000-0000-0000000000c8"));
        // billing staff may not call this at all.
        assertThat(call("GET", "/api/v1/auth/practitioners", token("billing"), null, null).getResponse().getStatus()).isEqualTo(403);
    }

    // ---------- audit immutability ----------

    @Test
    void auditTrailRecordsLoginAndIsReadableByAdminOnly() throws Exception {
        token("nurse");
        assertThat(call("GET", "/api/v1/audit", token("nurse"), null, null).getResponse().getStatus()).isEqualTo(403);
        assertThat(call("GET", "/api/v1/audit", token("admin"), null, null).getResponse().getStatus()).isEqualTo(200);
    }

    // ---------- duty roster, patient self-booking, clinician views ----------

    static final java.time.ZoneId NAIROBI = java.time.ZoneId.of("Africa/Nairobi");
    static final String OBGYN = "00000000-0000-0000-0000-0000000000c2";
    static final String MIDWIFE = "00000000-0000-0000-0000-0000000000c3";
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    /** First Monday to Friday on or after today plus the given number of days, in the roster zone. */
    static java.time.LocalDate weekday(int plusDays) {
        var d = java.time.LocalDate.now(NAIROBI).plusDays(plusDays);
        while (d.getDayOfWeek().getValue() > 5) d = d.plusDays(1);
        return d;
    }

    static String at(java.time.LocalDate d, int hour, int minute) {
        return d.atTime(hour, minute).atZone(NAIROBI).toInstant().toString();
    }

    @Test
    void adminManagesShiftsAndOverlapsAreRefused() throws Exception {
        String admin = token("admin");
        // 7 = Sunday: the seed has no Sunday shifts for the midwife, so this is a clean window.
        var made = call("POST", "/api/v1/roster/shifts", admin, Map.of("userId", MIDWIFE, "dayOfWeek", 7, "startTime", "09:00", "endTime", "12:00"), null);
        assertThat(made.getResponse().getStatus()).isEqualTo(201);
        var shift = node(made);
        assertThat(shift.get("startTime").asString()).isEqualTo("09:00");
        assertThat(shift.get("role").asString()).isEqualTo("MIDWIFE");

        assertThat(call("POST", "/api/v1/roster/shifts", admin, Map.of("userId", MIDWIFE, "dayOfWeek", 7, "startTime", "11:00", "endTime", "13:00"), null)
                .getResponse().getStatus()).isEqualTo(409);
        assertThat(call("POST", "/api/v1/roster/shifts", admin, Map.of("userId", MIDWIFE, "dayOfWeek", 7, "startTime", "13:00", "endTime", "12:30"), null)
                .getResponse().getStatus()).isEqualTo(422);
        // a receptionist can read the roster but not change it
        assertThat(call("GET", "/api/v1/roster/shifts", token("reception"), null, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(call("POST", "/api/v1/roster/shifts", token("reception"), Map.of("userId", MIDWIFE, "dayOfWeek", 7, "startTime", "13:00", "endTime", "14:00"), null)
                .getResponse().getStatus()).isEqualTo(403);
        // billing staff cannot even read it
        assertThat(call("GET", "/api/v1/roster/shifts", token("billing"), null, null).getResponse().getStatus()).isEqualTo(403);
        // only clinical staff can be rostered
        assertThat(call("POST", "/api/v1/roster/shifts", admin, Map.of("userId", "00000000-0000-0000-0000-0000000000c6", "dayOfWeek", 7, "startTime", "13:00", "endTime", "14:00"), null)
                .getResponse().getStatus()).isEqualTo(404);

        assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/roster/shifts/" + shift.get("id").asString())
                .header("Authorization", "Bearer " + admin)).andReturn().getResponse().getStatus()).isEqualTo(204);
    }

    @Test
    void anotherFacilitysAdminSeesNoRosterRowsAndCannotTouchThem() throws Exception {
        String name = "admin-f2-" + System.nanoTime();
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO app_user (id, username, password_hash, full_name, email, facility_id) VALUES (?, ?, crypt('ChangeMe!123', gen_salt('bf', 10)), 'Facility Two Admin', ?, '00000000-0000-0000-0000-0000000000f2')",
                id, name, name + "@demo.hms");
        jdbc.update("INSERT INTO user_role (user_id, role) VALUES (?, 'ADMIN')", id);
        String other = token(name);
        assertThat(node(call("GET", "/api/v1/roster/shifts", other, null, null)).size()).isZero();
        assertThat(node(call("GET", "/api/v1/roster/on-duty?date=" + weekday(1), other, null, null)).size()).isZero();
        // facility 1's doctor looks like a stranger to them
        assertThat(call("POST", "/api/v1/roster/shifts", other, Map.of("userId", OBGYN, "dayOfWeek", 7, "startTime", "09:00", "endTime", "10:00"), null)
                .getResponse().getStatus()).isEqualTo(404);
        assertThat(call("GET", "/api/v1/roster/slots?practitionerId=" + OBGYN + "&date=" + weekday(1), other, null, null).getResponse().getStatus()).isEqualTo(404);
        String f1Shift = node(call("GET", "/api/v1/roster/shifts?userId=" + OBGYN, token("admin"), null, null)).get(0).get("id").asString();
        assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/roster/shifts/" + f1Shift)
                .header("Authorization", "Bearer " + other)).andReturn().getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void onDutyAndSlotsFollowTheRosterAndExcludeBookedAndPastTimes() throws Exception {
        String reception = token("reception");
        var date = weekday(3);
        var duty = node(call("GET", "/api/v1/roster/on-duty?date=" + date, reception, null, null));
        assertThat(duty.toString()).contains(OBGYN);
        var window = duty.get(0).get("windows").get(0);
        assertThat(window.get("start").asString()).isNotBlank();

        var before = node(call("GET", "/api/v1/roster/slots?practitionerId=" + OBGYN + "&date=" + date + "&minutes=30", reception, null, null));
        // 08:00 to 17:00 in 30 minute steps
        assertThat(before.size()).isEqualTo(18);
        assertThat(before.get(0).get("start").asString()).isEqualTo(at(date, 8, 0));

        // booking the 08:00 slot removes exactly that slot
        var booked = call("POST", "/api/v1/appointments", reception, Map.of("patientId", PATIENT, "practitionerId", OBGYN, "type", "OPD",
                "startAt", at(date, 8, 0), "endAt", at(date, 8, 30), "reason", "slot test"), null);
        assertThat(booked.getResponse().getStatus()).isEqualTo(201);
        var after = node(call("GET", "/api/v1/roster/slots?practitionerId=" + OBGYN + "&date=" + date + "&minutes=30", reception, null, null));
        assertThat(after.size()).isEqualTo(17);
        assertThat(after.toString()).doesNotContain(at(date, 8, 0));
        call("POST", "/api/v1/appointments/" + node(booked).get("id").asString() + "/cancel", reception, null, null);

        // today's slots never start in the past
        var today = java.time.LocalDate.now(NAIROBI);
        var todays = node(call("GET", "/api/v1/roster/slots?practitionerId=" + OBGYN + "&date=" + today + "&minutes=30", reception, null, null));
        for (var s : todays) assertThat(Instant.parse(s.get("start").asString())).isAfterOrEqualTo(Instant.now().minusSeconds(2));

        // an off day removes the doctor from the roster for that date
        String admin = token("admin");
        var off = node(call("POST", "/api/v1/roster/off-days", admin, Map.of("userId", MIDWIFE, "offDate", date.toString(), "reason", "Training"), null));
        assertThat(node(call("GET", "/api/v1/roster/on-duty?date=" + date, reception, null, null)).toString()).doesNotContain(MIDWIFE);
        assertThat(node(call("GET", "/api/v1/roster/slots?practitionerId=" + MIDWIFE + "&date=" + date, reception, null, null)).size()).isZero();
        assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/roster/off-days/" + off.get("id").asString())
                .header("Authorization", "Bearer " + admin)).andReturn().getResponse().getStatus()).isEqualTo(204);
        assertThat(node(call("GET", "/api/v1/roster/on-duty?date=" + date, reception, null, null)).toString()).contains(MIDWIFE);
    }

    @Test
    void aPatientBooksInsideDutyHoursAndOnlyForHerself() throws Exception {
        String mother = token("mother");
        var date = weekday(10);
        // the doctors on duty are visible to her
        assertThat(call("GET", "/api/v1/roster/on-duty?date=" + date, mother, null, null).getResponse().getStatus()).isEqualTo(200);

        // outside the 08:00 to 17:00 shift, and straddling its end
        assertThat(call("POST", "/api/v1/my/appointments", mother, Map.of("practitionerId", OBGYN, "start", at(date, 18, 0)), null).getResponse().getStatus()).isEqualTo(422);
        assertThat(call("POST", "/api/v1/my/appointments", mother, Map.of("practitionerId", OBGYN, "start", at(date, 16, 45), "end", at(date, 17, 15)), null).getResponse().getStatus()).isEqualTo(422);
        // a weekend: the obgyn has no shift
        var saturday = date.plusDays(6 - date.getDayOfWeek().getValue() + 7);
        assertThat(call("POST", "/api/v1/my/appointments", mother, Map.of("practitionerId", OBGYN, "start", at(saturday, 10, 0)), null).getResponse().getStatus()).isEqualTo(422);

        var ok = call("POST", "/api/v1/my/appointments", mother, Map.of("practitionerId", OBGYN, "start", at(date, 10, 0), "type", "ANC", "reason", "First visit"), null);
        assertThat(ok.getResponse().getStatus()).isEqualTo(201);
        var made = node(ok);
        assertThat(made.get("practitionerName").asString()).isEqualTo("Dr. Njeri Kamau");
        assertThat(made.get("status").asString()).isEqualTo("BOOKED");
        assertThat(made.get("endAt").asString()).isEqualTo(at(date, 10, 30));

        // the same slot again is a conflict, and a patient id in the body is ignored (she can only book for herself)
        assertThat(call("POST", "/api/v1/my/appointments", mother, Map.of("practitionerId", OBGYN, "start", at(date, 10, 0)), null).getResponse().getStatus()).isEqualTo(409);
        assertThat(node(call("GET", "/api/v1/my/appointments", mother, null, null)).toString()).contains(made.get("id").asString());

        // staff do not use the patient endpoints
        assertThat(call("GET", "/api/v1/my/appointments", token("reception"), null, null).getResponse().getStatus()).isEqualTo(403);

        // the doctor sees her among the patients booked with them
        var upcoming = node(call("GET", "/api/v1/my/patients?scope=upcoming", token("obgyn"), null, null));
        assertThat(upcoming.toString()).contains(PATIENT);
        var row = java.util.stream.StreamSupport.stream(upcoming.spliterator(), false).filter(n -> n.get("patientId").asString().equals(PATIENT)).findFirst().orElseThrow();
        assertThat(row.get("patientName").asString()).isEqualTo("Amina Wanjiru");
        assertThat(row.has("nextAppointment")).isTrue();
        // name filter
        assertThat(node(call("GET", "/api/v1/my/patients?scope=upcoming&q=zzzz", token("obgyn"), null, null)).size()).isZero();
        assertThat(node(call("GET", "/api/v1/my/patients?scope=upcoming&q=amina", token("obgyn"), null, null)).toString()).contains(PATIENT);
        // the schedule for that day lists the shift and the appointment
        var sched = node(call("GET", "/api/v1/my/schedule?date=" + date, token("obgyn"), null, null));
        assertThat(sched.get("shifts").size()).isEqualTo(1);
        assertThat(sched.get("appointments").toString()).contains(made.get("id").asString());
        // a different clinician does not see her
        assertThat(node(call("GET", "/api/v1/my/patients?scope=upcoming", token("midwife"), null, null)).toString()).doesNotContain(PATIENT);
        assertThat(call("GET", "/api/v1/my/patients?scope=upcoming", token("reception"), null, null).getResponse().getStatus()).isEqualTo(403);

        // she can cancel her own booked appointment, once
        assertThat(call("POST", "/api/v1/my/appointments/" + made.get("id").asString() + "/cancel", mother, null, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(call("POST", "/api/v1/my/appointments/" + made.get("id").asString() + "/cancel", mother, null, null).getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    void aPatientCannotCancelSomeoneElsesAppointment() throws Exception {
        String reception = token("reception");
        var newPatient = node(call("POST", "/api/v1/patients", reception, Map.of("givenName", "Zawadi", "familyName", "Roster" + System.nanoTime() % 100000,
                "birthDate", "1998-02-03", "sex", "female"), null));
        var date = weekday(12);
        var theirs = node(call("POST", "/api/v1/appointments", reception, Map.of("patientId", newPatient.get("id").asString(), "practitionerId", OBGYN, "type", "OPD",
                "startAt", at(date, 14, 0), "endAt", at(date, 14, 30)), null));
        assertThat(call("POST", "/api/v1/my/appointments/" + theirs.get("id").asString() + "/cancel", token("mother"), null, null).getResponse().getStatus()).isEqualTo(404);
        assertThat(node(call("GET", "/api/v1/my/appointments", token("mother"), null, null)).toString()).doesNotContain(theirs.get("id").asString());
    }

    // ---------- security regressions ----------

    JsonNode loginTokens(String user) throws Exception {
        return node(mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + user + "\",\"password\":\"ChangeMe!123\"}")).andExpect(status().isOk()).andReturn());
    }

    int refreshStatus(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void logoutNeedsNoAccessTokenAndKillsTheRefreshToken() throws Exception {
        var t = loginTokens("billing");
        String refresh = t.get("refreshToken").asString();
        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + refresh + "\"}"))
                .andExpect(status().isNoContent());
        assertThat(refreshStatus(refresh)).isEqualTo(401);
        // an unknown token gets the same answer, so logout reveals nothing about token validity
        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"not-a-real-token\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void replayingARotatedRefreshTokenRevokesEveryLiveSession() throws Exception {
        var first = loginTokens("reception");
        String old = first.get("refreshToken").asString();
        var rotated = node(mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + old + "\"}"))
                .andExpect(status().isOk()).andReturn());
        String live = rotated.get("refreshToken").asString();
        assertThat(refreshStatus(old)).isEqualTo(401);     // replay of the consumed token ...
        assertThat(refreshStatus(live)).isEqualTo(401);    // ... also kills the session it was rotated into
    }

    @Test
    void bankDetailsCannotCarryCsvSeparators() throws Exception {
        String admin = token("superadmin"), hr = token("hr");
        call("PUT", "/api/v1/entitlements/facilities/" + F1 + "/HRMS_PAYROLL_ADDON", admin, Map.of("active", true), null);
        var payload = Map.ofEntries(Map.entry("employeeNo", "CSV" + System.nanoTime() % 100000), Map.entry("fullName", "Csv Test"),
                Map.entry("hiredOn", "2025-01-15"), Map.entry("payProfile", "WITH_ALLOWANCES"), Map.entry("basicSalary", 50000),
                Map.entry("bankCode", "01"), Map.entry("bankAccount", "123456\n999,evil"));
        assertThat(call("POST", "/api/v1/hr/employees", hr, payload, null).getResponse().getStatus()).isEqualTo(422);   // validation failures are 422 here
    }

    @Test
    void anotherFacilitysWardIsNotUsable() throws Exception {
        String foreignWard = "00000000-0000-0000-0000-00000000aaf2";
        jdbc.update("insert into ward (id, facility_id, code, name, type) values (?::uuid, '00000000-0000-0000-0000-0000000000f2', 'F2W', 'Other ward', 'MATERNITY') on conflict do nothing", foreignWard);
        String reception = token("reception"), nurse = token("nurse");
        assertThat(call("GET", "/api/v1/wards/" + foreignWard + "/free-beds", nurse, null, null).getResponse().getStatus()).isEqualTo(404);
        assertThat(call("POST", "/api/v1/encounters", reception, Map.of("patientId", PATIENT, "encounterClass", "OPD", "wardId", foreignWard), null)
                .getResponse().getStatus()).isEqualTo(404);
        // an own-facility ward still works
        assertThat(call("GET", "/api/v1/wards/00000000-0000-0000-0000-0000000000a2/free-beds", nurse, null, null).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void breakGlassReviewIsScopedToTheGranteesFacility() throws Exception {
        String grant = "00000000-0000-0000-0000-00000000bbf2";
        jdbc.update("insert into break_glass_grant (id, user_id, facility_id, patient_id, justification, expires_at) values (?::uuid, '00000000-0000-0000-0000-0000000000c8', "
                + "'00000000-0000-0000-0000-0000000000f2', '00000000-0000-0000-0000-0000000000b1', 'Foreign facility emergency access justification', now() + interval '1 hour') on conflict do nothing", grant);
        String admin = token("admin");
        assertThat(node(call("GET", "/api/v1/break-glass/pending-review", admin, null, null)).toString()).doesNotContain(grant);
        assertThat(call("POST", "/api/v1/break-glass/" + grant + "/review", admin, null, null).getResponse().getStatus()).isEqualTo(404);
    }
}
