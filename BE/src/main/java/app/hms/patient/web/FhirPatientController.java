package app.hms.patient.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.audit.Audited;
import app.hms.patient.AccessScope;
import app.hms.patient.internal.EncounterService;
import app.hms.patient.internal.PatientFhirMapper;
import app.hms.patient.internal.PatientService;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only FHIR R4 facade. SMART-on-FHIR scope mapping (patient/*.read, user/*.read) is a gateway concern: TODO scope enforcement. */
@RestController
@RequiresFeature(Feature.CORE_HMS)
@RequestMapping(value = "/fhir", produces = "application/fhir+json")
class FhirPatientController {
    private final PatientService patients;
    private final EncounterService encounters;

    FhirPatientController(PatientService patients, EncounterService encounters) { this.patients = patients; this.encounters = encounters; }

    @GetMapping("/Patient/{patientId}")
    @PreAuthorize("hasAnyRole('RECEPTIONIST','BILLING','OB_GYN','MIDWIFE','NURSE','PATIENT_MOTHER')")
    @Audited(action = "READ", resource = "Patient", idParam = "patientId")
    Map<String, Object> patient(@PathVariable UUID patientId) {
        return PatientFhirMapper.toFhir(patients.get(patientId, AccessScope.DEMOGRAPHIC));
    }

    @GetMapping("/Encounter/{id}")
    @PreAuthorize("hasAnyRole('RECEPTIONIST','OB_GYN','MIDWIFE','NURSE')")
    @Audited(action = "READ", resource = "Encounter")
    Map<String, Object> encounter(@PathVariable UUID id) { return PatientFhirMapper.toFhir(encounters.get(id)); }
}
