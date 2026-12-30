package app.hms.patient.internal;

import app.hms.audit.AuditService;
import app.hms.auth.BreakGlassQuery;
import app.hms.patient.AccessScope;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.security.Role;
import app.hms.shared.web.ApiException;
import org.springframework.stereotype.Component;

/**
 * RBAC (role → scope) + ABAC (facility match) + emergency override.
 * <ul>
 *   <li>CLINICAL: OB_GYN, MIDWIFE, NURSE   — ADMIN deliberately excluded (least privilege)</li>
 *   <li>BILLING: BILLING + clinical          · DEMOGRAPHIC: RECEPTIONIST + BILLING + clinical</li>
 *   <li>PATIENT_MOTHER: own record and her children's, any scope</li>
 *   <li>Cross-facility access requires an active break-glass grant, which is itself audited on every use.</li>
 * </ul>
 */
@Component
public class AccessPolicy {
    private final BreakGlassQuery breakGlass;
    private final AuditService audit;

    AccessPolicy(BreakGlassQuery breakGlass, AuditService audit) { this.breakGlass = breakGlass; this.audit = audit; }

    public void check(Patient p, AccessScope scope) {
        CurrentUser u = CurrentUser.require();
        if (u.has(Role.PATIENT_MOTHER)) {
            boolean own = p.getId().equals(u.patientId()) || (u.patientId() != null && u.patientId().equals(p.getMotherPatientId()));
            if (!own) throw ApiException.forbidden("not-your-record", "You may only view your own records");
            return;
        }
        boolean roleOk = switch (scope) {
            case CLINICAL -> u.isClinical();
            case BILLING -> u.isClinical() || u.has(Role.BILLING);
            case DEMOGRAPHIC -> u.isClinical() || u.hasAny(Role.RECEPTIONIST, Role.BILLING);
        };
        if (!roleOk) throw ApiException.forbidden("role-scope", "Your role does not permit " + scope.name().toLowerCase() + " access");

        if (u.facilityId() != null && u.facilityId().equals(p.getFacilityId())) return;

        if (breakGlass.hasActiveGrant(u.id(), p.getId())) {
            audit.event("BREAK_GLASS_ACCESS", "Patient").resource(p.getId()).patient(p.getId()).breakGlass(true).commit();
            return;
        }
        throw ApiException.forbidden("facility-scope",
                "Patient belongs to another facility. Emergency access requires break-glass with justification.");
    }
}
