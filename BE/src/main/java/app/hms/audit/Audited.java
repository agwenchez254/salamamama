package app.hms.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller/service method whose invocation must be written to the audit trail.
 * The patient subject is taken from a {@code patientId} UUID argument, a {@link app.hms.shared.security.PatientScoped}
 * argument, or the {@code PatientScoped} return value.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Audited {
    String action();
    String resource();
    /** Name of the UUID parameter that identifies the resource (default "id"). */
    String idParam() default "id";
}
