package app.hms.maternalcare.internal.domain;

import app.hms.shared.coding.CodeableConcept;

/** Pregnancy risk flags, each bound to an ICD-10 condition code for FHIR Condition export. Codes: verify against the licensed ICD edition in use. */
public enum RiskFlag {
    PREECLAMPSIA_RISK("O14.9", "Pre-eclampsia, unspecified"),
    GESTATIONAL_HYPERTENSION("O13", "Gestational [pregnancy-induced] hypertension without significant proteinuria"),
    GDM_RISK("O24.4", "Diabetes mellitus arising in pregnancy"),
    SEVERE_ANAEMIA("O99.0", "Anaemia complicating pregnancy, childbirth and the puerperium"),
    PREVIOUS_CAESAREAN("O34.2", "Maternal care due to uterine scar from previous surgery"),
    POSTNATAL_DEPRESSION_RISK("O99.3", "Mental disorders complicating pregnancy, childbirth and the puerperium"),
    ABNORMAL_FETAL_HEART_RATE("O36.8", "Maternal care for other specified fetal problems");

    private final String icd10;
    private final String display;

    RiskFlag(String icd10, String display) { this.icd10 = icd10; this.display = display; }

    public CodeableConcept coding() { return CodeableConcept.icd10(icd10, display); }
}
