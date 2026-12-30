package app.hms.auth.internal;

import app.hms.audit.AuditService;
import app.hms.auth.BreakGlassActivated;
import app.hms.auth.BreakGlassQuery;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Emergency ("break-the-glass") access: time-boxed, justified, audited, alerted, reviewed afterwards. */
@Service
public class BreakGlassService implements BreakGlassQuery {
    private static final Logger log = LoggerFactory.getLogger(BreakGlassService.class);

    private final BreakGlassRepository repo;
    private final SecurityProperties props;
    private final AuditService audit;
    private final ApplicationEventPublisher events;

    BreakGlassService(BreakGlassRepository repo, SecurityProperties props, AuditService audit, ApplicationEventPublisher events) {
        this.repo = repo; this.props = props; this.audit = audit; this.events = events;
    }

    @Transactional
    public BreakGlassGrant activate(UUID patientId, String justification) {
        var user = CurrentUser.require();
        if (justification == null || justification.trim().length() < 20) {
            throw ApiException.badRequest("justification-required", "A justification of at least 20 characters is required");
        }
        var g = new BreakGlassGrant();
        g.setId(UUID.randomUUID());
        g.setUserId(user.id());
        g.setFacilityId(user.facilityId());
        g.setPatientId(patientId);
        g.setJustification(justification.trim());
        g.setExpiresAt(Instant.now().plus(props.breakGlassTtl()));
        repo.save(g);
        audit.event("BREAK_GLASS", "Patient").resource(patientId).patient(patientId).breakGlass(true)
                .reason(g.getJustification()).commit();
        events.publishEvent(new BreakGlassActivated(g.getId(), user.id(), user.username(), patientId, g.getJustification(), g.getExpiresAt()));
        return g;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveGrant(UUID userId, UUID patientId) {
        return repo.existsByUserIdAndPatientIdAndRevokedAtIsNullAndExpiresAtAfter(userId, patientId, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<BreakGlassGrant> pendingReview() { return repo.findByFacilityIdAndReviewedAtIsNullOrderByGrantedAtDesc(callerFacility()); }

    @Transactional
    public void review(UUID grantId) {
        var me = CurrentUser.require();
        UUID facility = callerFacility();
        // Another facility's grant reads as not found.
        var g = repo.findById(grantId).filter(x -> facility.equals(x.getFacilityId())).orElseThrow(() -> ApiException.notFound("Break-glass grant", grantId));
        if (g.getUserId().equals(me.id())) throw ApiException.forbidden("self-review", "You cannot review your own emergency access");
        g.setReviewedBy(me.id());
        g.setReviewedAt(Instant.now());
        audit.event("BREAK_GLASS_REVIEW", "Patient").resource(g.getPatientId()).patient(g.getPatientId()).breakGlass(true).commit();
    }

    /** Alert hook: wire to pager/e-mail/SIEM. Runs after commit through the Modulith event registry (retried if it fails). */
    @ApplicationModuleListener
    void on(BreakGlassActivated e) {
        // The justification is free text from a clinician (it can carry clinical detail or injected line breaks), so it stays in the audit store.
        log.warn("BREAK-GLASS grant={} user={} patient={} until={}", e.grantId(), e.userId(), e.patientId(), e.expiresAt());
    }

    private static UUID callerFacility() {
        var f = CurrentUser.require().facilityId();
        if (f == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        return f;
    }
}
