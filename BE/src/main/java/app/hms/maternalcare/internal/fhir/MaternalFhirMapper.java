package app.hms.maternalcare.internal.fhir;

import app.hms.maternalcare.internal.domain.RiskFlag;
import app.hms.maternalcare.internal.model.AncVisit;
import app.hms.maternalcare.internal.model.ClinicalObservation;
import app.hms.maternalcare.internal.model.ImmunizationRecord;
import app.hms.maternalcare.internal.model.PostpartumVisit;
import app.hms.maternalcare.internal.model.PregnancyEpisode;
import app.hms.shared.fhir.Fhir;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Relational → FHIR R4 serializers. Internal tables never change shape to satisfy FHIR; this class is the seam.
 * TODO: MedicationRequest / DiagnosticReport mappers arrive with the pharmacy & orders module.
 */
public final class MaternalFhirMapper {
    private MaternalFhirMapper() {}

    public static Map<String, Object> observation(ClinicalObservation o) {
        var r = Fhir.resource("Observation", o.getId());
        r.put("status", switch (o.getStatus()) { case FINAL -> "final"; case AMENDED -> "amended"; case ENTERED_IN_ERROR -> "entered-in-error"; });
        r.put("category", List.of(Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/observation-category", "code", o.getCategory())))));
        r.put("code", Fhir.concept(o.getCode()));
        r.put("subject", Fhir.ref("Patient", o.getPatientId()));
        if (o.getEncounterId() != null) r.put("encounter", Fhir.ref("Encounter", o.getEncounterId()));
        r.put("effectiveDateTime", o.getEffectiveAt().toString());
        r.put("issued", o.getIssuedAt().toString());                       // differs from effective for late-arriving results
        r.put("performer", List.of(Fhir.ref("Practitioner", o.getRecordedBy())));
        if (o.getValueNumeric() != null) r.put("valueQuantity", Fhir.quantity(o.getValueNumeric(), o.getValueUnit()));
        else r.put("valueString", o.getValueText());
        if (o.getSupersedesId() != null) {
            r.put("extension", List.of(Map.of("url", "urn:hms:fhir:ext:supersedes", "valueReference", Fhir.ref("Observation", o.getSupersedesId()))));
            r.put("note", List.of(Map.of("text", "Correction: " + o.getCorrectionReason())));
        }
        // Provenance: manual / device / interface origin is carried as an identifier-free device note.
        r.put("device", Map.of("display", o.getSource().name() + (o.getSourceDetail() == null ? "" : ":" + o.getSourceDetail())));
        return r;
    }

    public static List<Map<String, Object>> conditions(PregnancyEpisode ep) {
        var out = new ArrayList<Map<String, Object>>();
        for (RiskFlag f : ep.getRiskFlags()) {
            var c = Fhir.resource("Condition", ep.getId() + "-" + f.name());
            c.put("clinicalStatus", Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/condition-clinical",
                    "code", ep.getStatus() == PregnancyEpisode.Status.CLOSED ? "resolved" : "active"))));
            c.put("category", List.of(Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/condition-category", "code", "problem-list-item")))));
            c.put("code", Fhir.concept(f.coding()));
            c.put("subject", Fhir.ref("Patient", ep.getPatientId()));
            c.put("recordedDate", ep.getCreatedAt().toString());
            out.add(c);
        }
        return out;
    }

    public static Map<String, Object> immunization(ImmunizationRecord i) {
        var r = Fhir.resource("Immunization", i.getId());
        r.put("status", switch (i.getStatus()) { case COMPLETED -> "completed"; case NOT_DONE -> "not-done"; default -> "not-done"; });
        r.put("vaccineCode", Fhir.concept(i.getVaccine()));
        r.put("patient", Fhir.ref("Patient", i.getPatientId()));
        if (i.getAdministeredAt() != null) r.put("occurrenceDateTime", i.getAdministeredAt().toString());
        else r.put("occurrenceString", "Due " + i.getDueDate() + (i.getStatus() == ImmunizationRecord.Status.DUE ? " (not yet given)" : ""));
        if (i.getLotNumber() != null) r.put("lotNumber", i.getLotNumber());
        r.put("protocolApplied", List.of(Map.of("doseNumberPositiveInt", Math.max(1, i.getDoseNumber()))));
        return r;
    }

    /** Pregnancy episode as a CarePlan whose activities are the ANC contacts and postpartum visits. */
    public static Map<String, Object> carePlan(PregnancyEpisode ep, List<AncVisit> anc, List<PostpartumVisit> pnc) {
        var r = Fhir.resource("CarePlan", ep.getId());
        r.put("status", switch (ep.getStatus()) { case ACTIVE, DELIVERED -> "active"; case CLOSED -> "completed"; case TERMINATED -> "revoked"; });
        r.put("intent", "plan");
        r.put("title", "Maternal care: antenatal to postpartum");
        r.put("subject", Fhir.ref("Patient", ep.getPatientId()));
        var period = new LinkedHashMap<String, Object>();
        period.put("start", ep.getCreatedAt().toString());
        period.put("end", ep.getEdd().toString());
        r.put("period", period);
        var acts = new ArrayList<Map<String, Object>>();
        for (AncVisit v : anc) acts.add(activity("ANC contact " + v.getVisitNumber(), v.getStatus().name(), v.getScheduledDate().toString()));
        for (PostpartumVisit v : pnc) acts.add(activity("Postpartum " + v.getType(), v.getStatus().name(), v.getDueAt().toString()));
        r.put("activity", acts);
        return r;
    }

    private static Map<String, Object> activity(String title, String status, String scheduled) {
        var detail = new LinkedHashMap<String, Object>();
        detail.put("kind", "Appointment");
        detail.put("description", title);
        detail.put("status", switch (status) { case "COMPLETED" -> "completed"; case "CANCELLED" -> "cancelled"; case "MISSED" -> "stopped"; default -> "scheduled"; });
        detail.put("scheduledString", scheduled);
        return Map.of("detail", detail);
    }

    public static Map<String, Object> bundle(List<Map<String, Object>> resources) {
        var b = new LinkedHashMap<String, Object>();
        b.put("resourceType", "Bundle");
        b.put("type", "searchset");
        b.put("total", resources.size());
        b.put("entry", resources.stream().map(r -> Map.of("resource", r)).toList());
        return b;
    }
}
