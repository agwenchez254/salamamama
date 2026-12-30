package app.hms.patient;

import app.hms.patient.internal.AccessPolicy;
import app.hms.patient.internal.ConsentRepository;
import app.hms.patient.internal.EncounterRepository;
import app.hms.patient.internal.Patient;
import app.hms.patient.internal.PatientRepository;
import app.hms.shared.web.ApiException;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The only door other modules use to reach patient data. Every call is policy-checked unless stated. */
@Service
public class PatientAccess {
    private final PatientRepository patients;
    private final AccessPolicy policy;
    private final ConsentRepository consents;
    private final EncounterRepository encounters;

    PatientAccess(PatientRepository patients, AccessPolicy policy, ConsentRepository consents, EncounterRepository encounters) {
        this.patients = patients; this.policy = policy; this.consents = consents; this.encounters = encounters;
    }

    /** DPA 2019: true when the latest consent record for this purpose is granted and not withdrawn. */
    @Transactional(readOnly = true)
    public boolean hasActiveConsent(UUID patientId, String purpose) {
        return consents.findFirstByPatientIdAndPurposeOrderByGrantedAtDesc(patientId, purpose)
                .map(c -> c.isGranted() && c.getWithdrawnAt() == null).orElse(false);
    }

    /** Loads the patient and enforces RBAC + facility ABAC + break-glass for the current user. */
    @Transactional(readOnly = true)
    public PatientSummary requireAccessible(UUID patientId, AccessScope scope) {
        Patient p = patients.findById(patientId).orElseThrow(() -> ApiException.notFound("Patient", patientId));
        policy.check(p, scope);
        return toSummary(p);
    }

    /** System-level lookup for schedulers and event listeners (no user context, no policy check). */
    @Transactional(readOnly = true)
    public PatientSummary lookup(UUID patientId) {
        return patients.findById(patientId).map(PatientAccess::toSummary)
                .orElseThrow(() -> ApiException.notFound("Patient", patientId));
    }

    /** Patients this practitioner has handled in a facility, with visit count and latest visit (system-level; the caller scopes by facility). */
    @Transactional(readOnly = true)
    public java.util.List<HandledVisit> handledBy(UUID practitionerId, UUID facilityId) {
        return encounters.handledBy(practitionerId, facilityId).stream().map(h -> new HandledVisit(h.patientId(), h.visits(), h.lastAt())).toList();
    }

    /** Creates the newborn's MPI record linked to the mother (caller already authorised the mother's chart). */
    @Transactional
    public UUID registerNewborn(UUID motherId, String sex, LocalDate birthDate) {
        Patient mother = patients.findById(motherId).orElseThrow(() -> ApiException.notFound("Patient", motherId));
        Patient baby = new Patient();
        baby.setId(UUID.randomUUID());
        baby.setMrn(patients.nextMrn());
        baby.setGivenName("Baby");
        baby.setFamilyName(mother.getFamilyName());
        baby.setBirthDate(birthDate);
        baby.setSex(sex);
        baby.setFacilityId(mother.getFacilityId());
        baby.setMotherPatientId(mother.getId());
        patients.save(baby);
        return baby.getId();
    }

    static PatientSummary toSummary(Patient p) {
        return new PatientSummary(p.getId(), p.getMrn(), p.getGivenName(), p.getFamilyName(), p.getBirthDate(), p.getSex(),
                p.getFacilityId(), p.getMotherPatientId());
    }
}
