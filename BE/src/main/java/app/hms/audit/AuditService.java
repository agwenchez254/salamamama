package app.hms.audit;

import app.hms.audit.internal.AuditEvent;
import app.hms.audit.internal.AuditEventRepository;
import app.hms.shared.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Append-only audit writer. Runs in its own transaction so that denied/failed attempts are
 * retained even when the business transaction rolls back.
 */
@Service
public class AuditService {
    private final AuditEventRepository repo;

    AuditService(AuditEventRepository repo) { this.repo = repo; }

    /** Fluent entry point. */
    public Entry event(String action, String resourceType) { return new Entry(action, resourceType); }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void write(Entry e) {
        var ev = new AuditEvent();
        ev.setId(UUID.randomUUID());
        ev.setAction(e.action);
        ev.setResourceType(e.resourceType);
        ev.setResourceId(e.resourceId);
        ev.setPatientId(e.patientId);
        ev.setOutcome(e.outcome);
        ev.setReason(e.reason);
        ev.setBeforeState(e.before);
        ev.setAfterState(e.after);
        ev.setBreakGlass(e.breakGlass);
        var user = e.actorOverride != null ? e.actorOverride : CurrentUser.orNull();
        if (user != null) {
            ev.setActorId(user.id());
            ev.setActorUsername(user.username());
            ev.setActorRoles(user.roles().stream().map(Enum::name).sorted().collect(Collectors.joining(",")));
        } else if (e.actorUsername != null) {
            ev.setActorUsername(e.actorUsername);
        }
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes sra) {
            HttpServletRequest r = sra.getRequest();
            ev.setSourceIp(r.getRemoteAddr());
            String ua = r.getHeader("User-Agent");
            ev.setUserAgent(ua == null ? null : ua.substring(0, Math.min(ua.length(), 255)));
            ev.setCorrelationId(r.getHeader("X-Request-Id"));
        }
        repo.save(ev);
    }

    public final class Entry {
        final String action;
        final String resourceType;
        String resourceId;
        UUID patientId;
        String outcome = "SUCCESS";
        String reason;
        String before;
        String after;
        boolean breakGlass;
        CurrentUser actorOverride;
        String actorUsername;

        Entry(String action, String resourceType) { this.action = action; this.resourceType = resourceType; }
        public Entry resource(Object id) { this.resourceId = id == null ? null : String.valueOf(id); return this; }
        public Entry patient(UUID id) { this.patientId = id; return this; }
        public Entry outcome(String o) { this.outcome = o; return this; }
        public Entry reason(String r) { this.reason = r; return this; }
        public Entry diff(String before, String after) { this.before = before; this.after = after; return this; }
        public Entry breakGlass(boolean b) { this.breakGlass = b; return this; }
        public Entry actor(CurrentUser u) { this.actorOverride = u; return this; }
        public Entry actorName(String n) { this.actorUsername = n; return this; }
        public void commit() { write(this); }
    }
}
