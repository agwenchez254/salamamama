/**
 * Master patient index, consent/DSAR, encounters, wards and beds.
 * Public API: {@link app.hms.patient.PatientAccess}, {@link app.hms.patient.PatientSummary}, {@link app.hms.patient.EncounterClosed}.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Patient & Encounter", allowedDependencies = {"auth", "audit", "entitlements", "shared"})
package app.hms.patient;
