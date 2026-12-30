package app.hms.patient;

import java.time.LocalDate;
import java.util.UUID;

/** Cross-module view of a patient (no encrypted identifiers). */
public record PatientSummary(UUID id, String mrn, String givenName, String familyName, LocalDate birthDate, String sex,
                             UUID facilityId, UUID motherPatientId) {}
