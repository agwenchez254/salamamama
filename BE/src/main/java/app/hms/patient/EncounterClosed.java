package app.hms.patient;

import java.time.Instant;
import java.util.UUID;

/** Published when an encounter finishes; billing reacts asynchronously (clinical flow never waits on it). */
public record EncounterClosed(UUID encounterId, UUID patientId, UUID facilityId, String encounterClass, Instant endedAt) {}
