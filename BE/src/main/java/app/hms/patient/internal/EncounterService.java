package app.hms.patient.internal;

import app.hms.patient.AccessScope;
import app.hms.patient.EncounterClosed;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EncounterService {
    private final EncounterRepository encounters;
    private final PatientRepository patients;
    private final BedRepository beds;
    private final WardRepository wards;
    private final AccessPolicy policy;
    private final ApplicationEventPublisher events;

    EncounterService(EncounterRepository encounters, PatientRepository patients, BedRepository beds, WardRepository wards,
                     AccessPolicy policy, ApplicationEventPublisher events) {
        this.encounters = encounters; this.patients = patients; this.beds = beds; this.wards = wards;
        this.policy = policy; this.events = events;
    }

    @Transactional
    public Encounter open(UUID patientId, Encounter.EncounterClass cls, UUID wardId, short priority, String complaint) {
        Patient p = patients.findById(patientId).orElseThrow(() -> ApiException.notFound("Patient", patientId));
        policy.check(p, AccessScope.DEMOGRAPHIC);
        CurrentUser u = CurrentUser.require();
        if (wardId != null) requireWard(wardId, p.getFacilityId());
        Encounter e = new Encounter();
        e.setId(UUID.randomUUID());
        e.setPatientId(patientId);
        e.setFacilityId(p.getFacilityId());
        e.setEncounterClass(cls);
        e.setWardId(wardId);
        e.setPriority(cls == Encounter.EncounterClass.EMERGENCY ? (short) Math.min(priority, 2) : priority);
        e.setChiefComplaint(complaint);
        e.setPractitionerId(u.isClinical() ? u.id() : null);
        return encounters.save(e);
    }

    @Transactional
    public Encounter triage(UUID id, short priority) {
        Encounter e = load(id);
        if (e.getStatus() != Encounter.Status.ARRIVED && e.getStatus() != Encounter.Status.TRIAGED) {
            throw ApiException.conflict("bad-state", "Only arrived encounters can be triaged");
        }
        e.setPriority(priority);
        e.setStatus(Encounter.Status.TRIAGED);
        return e;
    }

    @Transactional
    public Encounter start(UUID id) {
        Encounter e = load(id);
        if (!e.getStatus().isActive() || e.getStatus() == Encounter.Status.IN_PROGRESS) {
            throw ApiException.conflict("bad-state", "Encounter cannot be started from " + e.getStatus());
        }
        e.setStatus(Encounter.Status.IN_PROGRESS);
        e.setPractitionerId(CurrentUser.require().id());
        return e;
    }

    /** Bed allocation; the partial unique index makes concurrent allocation of one bed fail with 409. */
    @Transactional
    public Encounter admit(UUID id, UUID wardId, UUID bedId) {
        Encounter e = load(id);
        if (!e.getStatus().isActive()) throw ApiException.conflict("bad-state", "Encounter is not active");
        requireWard(wardId, e.getFacilityId());
        Bed bed = beds.findById(bedId).orElseThrow(() -> ApiException.notFound("Bed", bedId));
        if (!bed.getWardId().equals(wardId)) throw ApiException.badRequest("bed-ward-mismatch", "Bed is not in that ward");
        e.setEncounterClass(Encounter.EncounterClass.IPD);
        e.setWardId(wardId);
        e.setBedId(bedId);
        encounters.flush();
        return e;
    }

    /** Closing never depends on billing; the event is delivered asynchronously via the outbox. */
    @Transactional
    public Encounter close(UUID id) {
        Encounter e = load(id);
        if (!e.getStatus().isActive()) throw ApiException.conflict("bad-state", "Encounter already closed");
        e.setStatus(Encounter.Status.FINISHED);
        e.setEndedAt(Instant.now());
        e.setBedId(null);
        events.publishEvent(new EncounterClosed(e.getId(), e.getPatientId(), e.getFacilityId(), e.getEncounterClass().name(), e.getEndedAt()));
        return e;
    }

    @Transactional(readOnly = true)
    public Encounter get(UUID id) { return load(id); }

    private Encounter load(UUID id) {
        Encounter e = encounters.findById(id).orElseThrow(() -> ApiException.notFound("Encounter", id));
        Patient p = patients.findById(e.getPatientId()).orElseThrow();
        policy.check(p, AccessScope.DEMOGRAPHIC);
        return e;
    }

    @Transactional(readOnly = true)
    public Page<EncounterRepository.QueueRow> queue(UUID wardId, Set<Encounter.Status> statuses, Pageable pageable) {
        CurrentUser u = CurrentUser.require();
        if (u.facilityId() == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        Set<Encounter.Status> st = statuses == null || statuses.isEmpty()
                ? EnumSet.of(Encounter.Status.ARRIVED, Encounter.Status.TRIAGED, Encounter.Status.IN_PROGRESS) : statuses;
        return encounters.queue(u.facilityId(), wardId, st, pageable);
    }

    @Transactional(readOnly = true)
    public List<Ward> wards() { return wards.findByFacilityIdOrderByName(CurrentUser.require().facilityId()); }

    @Transactional(readOnly = true)
    public List<Bed> freeBeds(UUID wardId) {
        requireWard(wardId, null);
        return beds.findFree(wardId);
    }

    /** A ward must belong to the caller's own facility (and to the encounter's, when given). Another facility's ward reads as not found. */
    private Ward requireWard(UUID wardId, UUID encounterFacility) {
        UUID mine = CurrentUser.require().facilityId();
        return wards.findById(wardId)
                .filter(w -> mine != null && mine.equals(w.getFacilityId()) && (encounterFacility == null || encounterFacility.equals(w.getFacilityId())))
                .orElseThrow(() -> ApiException.notFound("Ward", wardId));
    }
}
