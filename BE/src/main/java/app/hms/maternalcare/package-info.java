/**
 * Antenatal, delivery/newborn and postpartum care. Clinical decision support only: rules raise escalations for
 * clinician review and never diagnose or act autonomously.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Maternal Care", allowedDependencies = {"patient", "audit", "entitlements", "shared"})
package app.hms.maternalcare;
