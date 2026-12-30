package app.hms.audit.web;

import app.hms.audit.internal.AuditEvent;
import app.hms.audit.internal.AuditEventRepository;
import app.hms.shared.web.PageResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit")
class AuditController {
    private final AuditEventRepository repo;

    AuditController(AuditEventRepository repo) { this.repo = repo; }

    record AuditEventView(UUID id, Instant occurredAt, UUID actorId, String actorUsername, String actorRoles,
                          String action, String resourceType, String resourceId, UUID patientId, String outcome,
                          String reason, String sourceIp, boolean breakGlass) {
        static AuditEventView of(AuditEvent a) {
            return new AuditEventView(a.getId(), a.getOccurredAt(), a.getActorId(), a.getActorUsername(), a.getActorRoles(),
                    a.getAction(), a.getResourceType(), a.getResourceId(), a.getPatientId(), a.getOutcome(),
                    a.getReason(), a.getSourceIp(), a.isBreakGlass());
        }
    }

    /** Access report for DSARs, privacy-officer review and break-glass follow-up. */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    PageResponse<AuditEventView> search(@RequestParam(required = false) UUID patientId,
                                        @RequestParam(required = false) UUID actorId,
                                        @RequestParam(defaultValue = "false") boolean breakGlassOnly,
                                        @RequestParam(required = false) Instant from,
                                        @RequestParam(required = false) Instant to,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "50") int size) {
        Instant f = from != null ? from : Instant.now().minus(30, ChronoUnit.DAYS);
        Instant t = to != null ? to : Instant.now().plus(1, ChronoUnit.DAYS);
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by(Sort.Direction.DESC, "occurredAt"));
        return PageResponse.of(repo.search(patientId, actorId, breakGlassOnly, f, t, pageable), AuditEventView::of);
    }
}
