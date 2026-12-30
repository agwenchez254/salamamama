/**
 * Immutable audit trail. Public API (this package): {@link app.hms.audit.AuditService}, {@link app.hms.audit.Audited}.
 * Everything under {@code internal} is module-private.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Audit", allowedDependencies = "shared")
package app.hms.audit;
