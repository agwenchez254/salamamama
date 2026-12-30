package app.hms.appointment.internal;

import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AppointmentService {
    private final AppointmentRepository repo;
    private final PatientAccess patients;

    AppointmentService(AppointmentRepository repo, PatientAccess patients) { this.repo = repo; this.patients = patients; }

    @Transactional
    public Appointment book(UUID patientId, UUID practitionerId, Appointment.Type type, Instant start, Instant end, String reason) {
        var patient = patients.requireAccessible(patientId, AccessScope.DEMOGRAPHIC);
        validateWindow(start, end);
        if (repo.hasConflict(practitionerId, patientId, start, end, new UUID(0, 0))) {
            throw ApiException.conflict("slot-conflict", "The practitioner or patient already has an appointment in that window");
        }
        var a = new Appointment();
        a.setId(UUID.randomUUID());
        a.setPatientId(patientId);
        a.setPractitionerId(practitionerId);
        a.setFacilityId(patient.facilityId());
        a.setType(type);
        a.setStartAt(start);
        a.setEndAt(end);
        a.setReason(reason);
        a.setCreatedBy(CurrentUser.require().id());
        // saveAndFlush so the exclusion constraint (the real guard against concurrent bookings) fires inside this call → 409.
        return repo.saveAndFlush(a);
    }

    @Transactional
    public Appointment reschedule(UUID id, Instant start, Instant end) {
        var a = load(id);
        if (!a.getStatus().blocksSlot()) throw ApiException.conflict("bad-state", "Only booked appointments can be rescheduled");
        validateWindow(start, end);
        if (repo.hasConflict(a.getPractitionerId(), a.getPatientId(), start, end, a.getId())) {
            throw ApiException.conflict("slot-conflict", "The practitioner or patient already has an appointment in that window");
        }
        a.setStartAt(start);
        a.setEndAt(end);
        repo.flush();
        return a;
    }

    @Transactional
    public Appointment transition(UUID id, Appointment.Status to) {
        var a = load(id);
        boolean ok = switch (a.getStatus()) {
            case BOOKED -> to == Appointment.Status.CHECKED_IN || to == Appointment.Status.CANCELLED || to == Appointment.Status.NO_SHOW;
            case CHECKED_IN -> to == Appointment.Status.COMPLETED || to == Appointment.Status.CANCELLED;
            default -> false;
        };
        if (!ok) throw ApiException.conflict("bad-state", "Cannot move appointment from " + a.getStatus() + " to " + to);
        a.setStatus(to);
        return a;
    }

    @Transactional(readOnly = true)
    public List<Appointment> list(Instant from, Instant to, UUID practitionerId, UUID patientId) {
        var u = CurrentUser.require();
        if (u.facilityId() == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        if (patientId != null) patients.requireAccessible(patientId, AccessScope.DEMOGRAPHIC);
        return repo.find(u.facilityId(), from, to, practitionerId, patientId);
    }

    private Appointment load(UUID id) {
        var a = repo.findById(id).orElseThrow(() -> ApiException.notFound("Appointment", id));
        patients.requireAccessible(a.getPatientId(), AccessScope.DEMOGRAPHIC);
        return a;
    }

    private static void validateWindow(Instant start, Instant end) {
        if (!end.isAfter(start)) throw ApiException.unprocessable("window", "End must be after start");
        long minutes = Duration.between(start, end).toMinutes();
        if (minutes < 5 || minutes > 240) throw ApiException.unprocessable("duration", "Appointments must be 5 to 240 minutes");
        if (start.isBefore(Instant.now().minus(Duration.ofMinutes(5)))) throw ApiException.unprocessable("past", "Cannot book in the past");
    }
}
