package app.hms.shared.coding;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Auditable terminology binding: system URI + version + code + display (FHIR Coding). */
@Embeddable
public record CodeableConcept(
        @Column(name = "code_system") String system,
        @Column(name = "code_version") String version,
        @Column(name = "code") String code,
        @Column(name = "code_display") String display) {

    public static CodeableConcept loinc(String code, String display) {
        return new CodeableConcept(Systems.LOINC, null, code, display);
    }
    public static CodeableConcept icd10(String code, String display) {
        return new CodeableConcept(Systems.ICD10, "2019", code, display);
    }
    public static CodeableConcept snomed(String code, String display) {
        return new CodeableConcept(Systems.SNOMED, null, code, display);
    }
    public static CodeableConcept local(String code, String display) {
        return new CodeableConcept(Systems.LOCAL, null, code, display);
    }
}
