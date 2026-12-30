package app.hms.audit.internal;

import app.hms.audit.AuditService;
import app.hms.audit.Audited;
import app.hms.shared.security.PatientScoped;
import app.hms.shared.web.ApiException;
import java.lang.reflect.Parameter;
import java.util.UUID;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/** Writes an AuditEvent around every {@link Audited} method: SUCCESS, DENIED or FAILURE. */
@Aspect
@Component
class AuditAspect {
    private final AuditService audit;

    AuditAspect(AuditService audit) { this.audit = audit; }

    @Around("@annotation(audited)")
    Object around(ProceedingJoinPoint pjp, Audited audited) throws Throwable {
        UUID[] subject = new UUID[2]; // [patientId, resourceId]
        extractFromArgs(pjp, audited, subject);
        try {
            Object result = pjp.proceed();
            if (result instanceof PatientScoped ps && subject[0] == null) subject[0] = ps.patientId();
            audit.event(audited.action(), audited.resource()).resource(subject[1]).patient(subject[0]).commit();
            return result;
        } catch (AccessDeniedException | ApiException e) {
            boolean denied = e instanceof AccessDeniedException
                    || (e instanceof ApiException ae && ae.status().value() == 403);
            audit.event(audited.action(), audited.resource()).resource(subject[1]).patient(subject[0])
                    .outcome(denied ? "DENIED" : "FAILURE").reason(e.getMessage()).commit();
            throw e;
        }
    }

    private void extractFromArgs(ProceedingJoinPoint pjp, Audited a, UUID[] out) {
        var method = ((MethodSignature) pjp.getSignature()).getMethod();
        Parameter[] params = method.getParameters();
        Object[] args = pjp.getArgs();
        for (int i = 0; i < params.length; i++) {
            if (args[i] instanceof UUID u) {
                if (params[i].getName().equals("patientId")) out[0] = u;
                if (params[i].getName().equals(a.idParam())) out[1] = u;
            } else if (args[i] instanceof PatientScoped ps && out[0] == null) {
                out[0] = ps.patientId();
            }
        }
        if (out[0] == null && "Patient".equals(a.resource())) out[0] = out[1];
    }
}
