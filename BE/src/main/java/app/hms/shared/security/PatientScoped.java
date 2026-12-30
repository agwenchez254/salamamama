package app.hms.shared.security;

import java.util.UUID;

/** Implemented by request/response DTOs that belong to a patient, so audit can record the data subject. */
public interface PatientScoped {
    UUID patientId();
}
