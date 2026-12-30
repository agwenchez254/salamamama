/** Conflict-checked scheduling. Depends only on the patient module's public API. */
@org.springframework.modulith.ApplicationModule(displayName = "Appointments", allowedDependencies = {"patient", "audit", "entitlements", "shared"})
package app.hms.appointment;
