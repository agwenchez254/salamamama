package app.hms.patient.internal;

import app.hms.shared.coding.Systems;
import app.hms.shared.fhir.Fhir;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Relational → FHIR R4 serializers for Patient and Encounter. Encrypted identifiers are only emitted
 * when the caller is already authorised for the patient (policy is enforced before mapping).
 */
public final class PatientFhirMapper {
    private PatientFhirMapper() {}

    public static Map<String, Object> toFhir(Patient p) {
        var r = Fhir.resource("Patient", p.getId());
        r.put("meta", Map.of("profile", List.of("http://hl7.org/fhir/StructureDefinition/Patient")));
        var ids = new ArrayList<Map<String, Object>>();
        ids.add(Map.of("use", "usual", "system", "urn:hms:mrn", "value", p.getMrn()));
        if (p.getNationalId() != null) ids.add(Map.of("use", "official", "system", Systems.NATIONAL_ID, "value", p.getNationalId()));
        r.put("identifier", ids);
        r.put("active", !p.isDeceased());
        r.put("name", List.of(Map.of("use", "official", "family", p.getFamilyName(), "given", List.of(p.getGivenName()))));
        r.put("gender", switch (p.getSex().toLowerCase()) { case "male" -> "male"; case "female" -> "female"; case "other" -> "other"; default -> "unknown"; });
        r.put("birthDate", p.getBirthDate().toString());
        r.put("deceasedBoolean", p.isDeceased());
        if (p.getPhone() != null) r.put("telecom", List.of(Map.of("system", "phone", "value", p.getPhone())));
        if (p.getAddress() != null) r.put("address", List.of(Map.of("text", p.getAddress())));
        r.put("managingOrganization", Fhir.ref("Organization", p.getFacilityId()));
        if (p.getMotherPatientId() != null) {
            r.put("link", List.of(Map.of("other", Fhir.ref("Patient", p.getMotherPatientId()), "type", "seealso")));
        }
        return r;
    }

    public static Map<String, Object> toFhir(Encounter e) {
        var r = Fhir.resource("Encounter", e.getId());
        r.put("status", switch (e.getStatus()) {
            case ARRIVED -> "arrived"; case TRIAGED -> "triaged"; case IN_PROGRESS -> "in-progress";
            case FINISHED -> "finished"; case CANCELLED -> "cancelled"; });
        var cls = new LinkedHashMap<String, Object>();
        cls.put("system", "http://terminology.hl7.org/CodeSystem/v3-ActCode");
        cls.put("code", switch (e.getEncounterClass()) { case OPD -> "AMB"; case IPD -> "IMP"; case EMERGENCY -> "EMER"; });
        r.put("class", cls);
        r.put("priority", Map.of("text", "triage-" + e.getPriority()));
        r.put("subject", Fhir.ref("Patient", e.getPatientId()));
        var period = new LinkedHashMap<String, Object>();
        period.put("start", e.getStartedAt().toString());
        if (e.getEndedAt() != null) period.put("end", e.getEndedAt().toString());
        r.put("period", period);
        if (e.getChiefComplaint() != null) r.put("reasonCode", List.of(Map.of("text", e.getChiefComplaint())));
        if (e.getWardId() != null) r.put("location", List.of(Map.of("location", Fhir.ref("Location", e.getBedId() != null ? e.getBedId() : e.getWardId()))));
        r.put("serviceProvider", Fhir.ref("Organization", e.getFacilityId()));
        return r;
    }
}
