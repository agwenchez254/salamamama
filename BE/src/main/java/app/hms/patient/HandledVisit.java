package app.hms.patient;

import java.time.Instant;
import java.util.UUID;

/** A patient a practitioner has personally handled in encounters. */
public record HandledVisit(UUID patientId, long visits, Instant lastAt) {}
