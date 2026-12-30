package app.hms.maternalcare.internal.service;

import app.hms.audit.AuditService;
import app.hms.maternalcare.internal.domain.Severity;
import app.hms.maternalcare.internal.model.Escalation;
import app.hms.maternalcare.internal.model.Referral;
import app.hms.maternalcare.internal.model.Repositories;
import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Red-flag escalation queue and referral tracking. Escalations are idempotent on their key. */
@Service
public class EscalationService {
    public record Cmd(UUID patientId, UUID episodeId, UUID facilityId, Escalation.SourceType type, UUID sourceId,
                      Severity severity, String reason, String idempotencyKey) {}
    public record EscalationRaised(UUID escalationId, UUID patientId, UUID facilityId, Severity severity, String reason) {}

    private static final Logger log = LoggerFactory.getLogger(EscalationService.class);

    private final Repositories.Escalations escalations;
    private final Repositories.Referrals referrals;
    private final PatientAccess patients;
    private final ApplicationEventPublisher events;
    private final AuditService audit;

    EscalationService(Repositories.Escalations escalations, Repositories.Referrals referrals, PatientAccess patients,
                      ApplicationEventPublisher events, AuditService audit) {
        this.escalations = escalations; this.referrals = referrals; this.patients = patients; this.events = events; this.audit = audit;
    }

    /** Idempotent raise used by rules, EPDS, schedulers and the manual symptom path. Safe without a user context. */
    @Transactional
    public Escalation raise(Cmd c) {
        var existing = escalations.findByIdempotencyKey(c.idempotencyKey());
        if (existing.isPresent()) {
            // A key is only a replay when it names the same patient and facility; otherwise it must not return (or hide) someone else's alert.
            var x = existing.get();
            if (!x.getPatientId().equals(c.patientId()) || !java.util.Objects.equals(x.getFacilityId(), c.facilityId())) {
                throw ApiException.conflict("idempotency-mismatch", "This Idempotency-Key was already used for a different request");
            }
            return x;
        }
        var e = new Escalation();
        e.setId(UUID.randomUUID());
        e.setPatientId(c.patientId());
        e.setEpisodeId(c.episodeId());
        e.setFacilityId(c.facilityId());
        e.setSourceType(c.type());
        e.setSourceId(c.sourceId());
        e.setSeverity(c.severity());
        e.setReason(c.reason().length() > 500 ? c.reason().substring(0, 500) : c.reason());
        e.setIdempotencyKey(c.idempotencyKey());
        var user = CurrentUser.orNull();
        e.setRaisedBy(user == null ? null : user.id());
        escalations.save(e);
        events.publishEvent(new EscalationRaised(e.getId(), e.getPatientId(), e.getFacilityId(), e.getSeverity(), e.getReason()));
        return e;
    }

    /** Manual path (clinician reports red-flag symptoms). The client supplies the Idempotency-Key header. */
    @Transactional
    public Escalation raiseSymptoms(UUID patientId, UUID episodeId, List<String> symptoms, String notes, String idempotencyKey) {
        var p = patients.requireAccessible(patientId, AccessScope.CLINICAL);
        Set<String> emergent = Set.of("CONVULSION", "HEAVY_BLEEDING", "SUICIDAL_THOUGHTS", "SHORTNESS_OF_BREATH", "UNCONSCIOUS");
        Severity sev = symptoms.stream().anyMatch(emergent::contains) ? Severity.EMERGENT : Severity.URGENT;
        String reason = "Reported: " + String.join(", ", symptoms) + (notes == null || notes.isBlank() ? "" : " — " + notes);
        return raise(new Cmd(patientId, episodeId, p.facilityId(), Escalation.SourceType.SYMPTOM, null, sev, reason, "sym-" + patientId + "-" + idempotencyKey));
    }

    @Transactional(readOnly = true)
    public Page<Escalation> queue(Set<Escalation.Status> statuses, Severity minSeverity, Pageable pageable) {
        var u = CurrentUser.require();
        if (u.facilityId() == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        Set<Escalation.Status> st = statuses == null || statuses.isEmpty()
                ? EnumSet.of(Escalation.Status.OPEN, Escalation.Status.ACKNOWLEDGED, Escalation.Status.IN_PROGRESS) : statuses;
        Set<Severity> sev = EnumSet.noneOf(Severity.class);
        for (Severity s : Severity.values()) if (minSeverity == null || s.atLeast(minSeverity)) sev.add(s);
        return escalations.queue(u.facilityId(), st, sev, pageable);
    }

    @Transactional
    public Escalation transition(UUID id, Escalation.Status next, String note) {
        var e = escalations.findById(id).orElseThrow(() -> ApiException.notFound("Escalation", id));
        patients.requireAccessible(e.getPatientId(), AccessScope.CLINICAL);
        if (next == Escalation.Status.RESOLVED && (note == null || note.isBlank())) {
            throw ApiException.unprocessable("resolution-note", "A resolution note is required");
        }
        var before = e.getStatus();
        e.moveTo(next);
        if (next == Escalation.Status.ACKNOWLEDGED) e.setAssignedTo(CurrentUser.require().id());
        if (next == Escalation.Status.RESOLVED) e.setResolutionNote(note);
        audit.event("UPDATE", "Escalation").resource(id).patient(e.getPatientId()).diff(before.name(), next.name()).commit();
        return e;
    }

    /** System resolution (e.g., overdue visit finally completed). */
    @Transactional
    public void autoResolve(UUID escalationId, String note) {
        if (escalationId == null) return;
        escalations.findById(escalationId).ifPresent(e -> {
            if (e.getStatus().canMoveTo(Escalation.Status.RESOLVED)) {
                e.moveTo(Escalation.Status.RESOLVED);
                e.setResolutionNote(note);
            }
        });
    }

    // ---- referrals ----

    @Transactional
    public Referral refer(UUID patientId, UUID episodeId, UUID escalationId, Referral.Type type, String destination, String notes) {
        patients.requireAccessible(patientId, AccessScope.CLINICAL);
        return createReferral(patientId, episodeId, escalationId, type, destination, notes);
    }

    @Transactional
    public Referral createReferral(UUID patientId, UUID episodeId, UUID escalationId, Referral.Type type, String destination, String notes) {
        var r = new Referral();
        r.setId(UUID.randomUUID());
        r.setPatientId(patientId);
        r.setEpisodeId(episodeId);
        r.setEscalationId(escalationId);
        r.setType(type);
        r.setDestination(destination);
        r.setNotes(notes);
        var u = CurrentUser.orNull();
        r.setRequestedBy(u == null ? null : u.id());
        return referrals.save(r);
    }

    @Transactional
    public Referral updateReferral(UUID id, Referral.Status status, Instant scheduledFor) {
        var r = referrals.findById(id).orElseThrow(() -> ApiException.notFound("Referral", id));
        patients.requireAccessible(r.getPatientId(), AccessScope.CLINICAL);
        boolean ok = switch (r.getStatus()) {
            case REQUESTED -> status == Referral.Status.SCHEDULED || status == Referral.Status.DECLINED || status == Referral.Status.CANCELLED;
            case SCHEDULED -> status == Referral.Status.ATTENDED || status == Referral.Status.DECLINED || status == Referral.Status.CANCELLED;
            default -> false;
        };
        if (!ok) throw ApiException.conflict("bad-state", "Referral cannot move from " + r.getStatus() + " to " + status);
        r.setStatus(status);
        if (status == Referral.Status.SCHEDULED) {
            if (scheduledFor == null) throw ApiException.unprocessable("scheduled-for", "scheduledFor is required");
            r.setScheduledFor(scheduledFor);
        }
        if (status == Referral.Status.ATTENDED) r.setAttendedAt(Instant.now());
        return r;
    }

    @Transactional(readOnly = true)
    public List<Referral> referralsFor(UUID patientId) {
        patients.requireAccessible(patientId, AccessScope.CLINICAL);
        return referrals.findByPatientIdOrderByRequestedAtDesc(patientId);
    }

    /** Alert hook: wire to SMS/push/pager. Retried via the Modulith event registry if it throws. */
    @ApplicationModuleListener
    void on(EscalationRaised e) {
        log.warn("ESCALATION {} patient={} facility={} reason=\"{}\"", e.severity(), e.patientId(), e.facilityId(), e.reason());
    }
}
