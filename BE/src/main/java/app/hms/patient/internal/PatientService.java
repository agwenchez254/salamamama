package app.hms.patient.internal;

import app.hms.audit.AuditService;
import app.hms.patient.AccessScope;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.crypto.FieldCipher;
import app.hms.shared.security.Role;
import app.hms.shared.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PatientService {
    public record RegisterCommand(String givenName, String familyName, LocalDate birthDate, String sex, String phone,
                                  String nationalId, String address) {}

    private final PatientRepository patients;
    private final ConsentRepository consents;
    private final DsarRepository dsars;
    private final AccessPolicy policy;
    private final FieldCipher cipher;
    private final AuditService audit;

    PatientService(PatientRepository patients, ConsentRepository consents, DsarRepository dsars, AccessPolicy policy,
                   FieldCipher cipher, AuditService audit) {
        this.patients = patients; this.consents = consents; this.dsars = dsars; this.policy = policy;
        this.cipher = cipher; this.audit = audit;
    }

    @Transactional
    public Patient register(RegisterCommand c) {
        CurrentUser u = CurrentUser.require();
        if (u.facilityId() == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        if (c.birthDate().isAfter(LocalDate.now())) throw ApiException.unprocessable("birth-date", "Birth date cannot be in the future");
        Patient p = new Patient();
        if (c.nationalId() != null && !c.nationalId().isBlank()) {
            String hash = cipher.blindIndex(c.nationalId());
            patients.findByNationalIdHash(hash).ifPresent(x -> {
                throw ApiException.conflict("duplicate-patient", "A patient with this national ID already exists (MRN " + x.getMrn() + ")");
            });
            p.setNationalId(c.nationalId().trim());
            p.setNationalIdHash(hash);
        }
        p.setId(UUID.randomUUID());
        p.setMrn(patients.nextMrn());
        p.setGivenName(c.givenName().trim());
        p.setFamilyName(c.familyName().trim());
        p.setBirthDate(c.birthDate());
        p.setSex(c.sex());
        p.setPhone(c.phone());
        p.setAddress(c.address());
        p.setFacilityId(u.facilityId());
        p.setCreatedBy(u.id());
        return patients.save(p);
    }

    @Transactional(readOnly = true)
    public Patient get(UUID id, AccessScope scope) {
        Patient p = patients.findById(id).orElseThrow(() -> ApiException.notFound("Patient", id));
        policy.check(p, scope);
        return p;
    }

    @Transactional(readOnly = true)
    public Page<Patient> search(String q, Pageable pageable) {
        CurrentUser u = CurrentUser.require();
        if (u.facilityId() == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        String term = q.trim();
        // National ID is matched exactly through the blind index (never LIKE on ciphertext).
        var byNid = patients.findByNationalIdHash(cipher.blindIndex(term));
        if (byNid.isPresent() && u.facilityId().equals(byNid.get().getFacilityId())) {
            return new org.springframework.data.domain.PageImpl<>(List.of(byNid.get()), pageable, 1);
        }
        return patients.search(u.facilityId(), term, pageable);
    }

    /** Demographic rectification (DPA right to rectification). Audit stores which fields changed, never raw values. */
    @Transactional
    public Patient rectify(UUID id, RegisterCommand c, String reason) {
        Patient p = get(id, AccessScope.DEMOGRAPHIC);
        List<String> changed = new ArrayList<>();
        if (!Objects.equals(p.getGivenName(), c.givenName())) { p.setGivenName(c.givenName()); changed.add("givenName"); }
        if (!Objects.equals(p.getFamilyName(), c.familyName())) { p.setFamilyName(c.familyName()); changed.add("familyName"); }
        if (!Objects.equals(p.getBirthDate(), c.birthDate())) { p.setBirthDate(c.birthDate()); changed.add("birthDate"); }
        if (!Objects.equals(p.getSex(), c.sex())) { p.setSex(c.sex()); changed.add("sex"); }
        if (!Objects.equals(p.getPhone(), c.phone())) { p.setPhone(c.phone()); changed.add("phone"); }
        if (!Objects.equals(p.getAddress(), c.address())) { p.setAddress(c.address()); changed.add("address"); }
        p.setUpdatedAt(Instant.now());
        audit.event("CORRECT", "Patient").resource(id).patient(id).reason(reason)
                .diff("fields:" + String.join(",", changed), "updated").commit();
        return p;
    }

    @Transactional
    public PatientConsent recordConsent(UUID patientId, String purpose, String lawfulBasis, String recipient, boolean granted) {
        get(patientId, AccessScope.DEMOGRAPHIC);
        if (granted && "CONSENT".equals(lawfulBasis) && ("HIE_SHARING".equals(purpose) || "RESEARCH".equals(purpose)) && recipient == null) {
            throw ApiException.unprocessable("recipient-required", "Third-party sharing consent must name the recipient");
        }
        var c = new PatientConsent();
        c.setId(UUID.randomUUID());
        c.setPatientId(patientId);
        c.setPurpose(purpose);
        c.setLawfulBasis(lawfulBasis);
        c.setRecipient(recipient);
        c.setGranted(granted);
        c.setRecordedBy(CurrentUser.require().id());
        return consents.save(c);
    }

    @Transactional(readOnly = true)
    public List<PatientConsent> consentsOf(UUID patientId) {
        get(patientId, AccessScope.DEMOGRAPHIC);
        return consents.findByPatientIdOrderByGrantedAtDesc(patientId);
    }

    @Transactional
    public DsarRequest openDsar(UUID patientId, String type, String details) {
        get(patientId, AccessScope.DEMOGRAPHIC);
        var d = new DsarRequest();
        d.setId(UUID.randomUUID());
        d.setPatientId(patientId);
        d.setType(type);
        d.setDetails(details);
        d.setDueAt(Instant.now().plus(Duration.ofDays(30)));   // DPA 2019 response window; verify with ODPC guidance
        return dsars.save(d);
    }

    @Transactional(readOnly = true)
    public List<DsarRequest> openDsars() { return dsars.findByStatusOrderByDueAtAsc("OPEN"); }

    @Transactional
    public DsarRequest completeDsar(UUID id, String note) {
        var d = dsars.findById(id).orElseThrow(() -> ApiException.notFound("DSAR", id));
        d.setStatus("COMPLETED");
        d.setCompletedAt(Instant.now());
        d.setHandledBy(CurrentUser.require().id());
        d.setOutcomeNote(note);
        audit.event("DSAR_COMPLETE", "Patient").resource(id).patient(d.getPatientId()).reason(note).commit();
        return d;
    }

    static boolean isPortal(CurrentUser u) { return u.has(Role.PATIENT_MOTHER); }
}
