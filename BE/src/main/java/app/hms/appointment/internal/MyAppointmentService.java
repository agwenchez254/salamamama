package app.hms.appointment.internal;

import app.hms.auth.StaffDirectory;
import app.hms.patient.AccessScope;
import app.hms.patient.PatientAccess;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A patient's own appointments. Books only for the caller's linked patient record, and only inside the doctor's duty hours. */
@Service
public class MyAppointmentService {
    public record Row(Appointment appointment, String practitionerName) {}

    private final AppointmentRepository repo;
    private final AppointmentService appointments;
    private final RosterService roster;
    private final PatientAccess patients;
    private final StaffDirectory staff;

    MyAppointmentService(AppointmentRepository repo, AppointmentService appointments, RosterService roster, PatientAccess patients, StaffDirectory staff) {
        this.repo = repo; this.appointments = appointments; this.roster = roster; this.patients = patients; this.staff = staff;
    }

    private static UUID mine() {
        UUID p = CurrentUser.require().patientId();
        if (p == null) throw ApiException.badRequest("no-patient", "This account is not linked to a patient record");
        return p;
    }

    @Transactional(readOnly = true)
    public List<Row> list() {
        var rows = repo.findByPatientIdOrderByStartAtDesc(mine());
        Map<UUID, StaffDirectory.Staff> names = staff.byIds(rows.stream().map(Appointment::getPractitionerId).distinct().toList());
        return rows.stream().map(a -> new Row(a, name(names, a))).toList();
    }

    @Transactional
    public Row book(UUID practitionerId, Instant start, Instant end, Appointment.Type type, String reason) {
        UUID patientId = mine();
        UUID facility = patients.requireAccessible(patientId, AccessScope.DEMOGRAPHIC).facilityId();
        var doctor = roster.clinicianOf(practitionerId, facility);
        Instant to = end != null ? end : start.plus(Duration.ofMinutes(30));
        roster.requireOnDuty(facility, practitionerId, start, to);
        var a = appointments.book(patientId, practitionerId, type != null ? type : Appointment.Type.OPD, start, to, reason);
        return new Row(a, doctor.fullName());
    }

    @Transactional
    public Row cancel(UUID id) {
        UUID patientId = mine();
        var a = repo.findById(id).filter(x -> x.getPatientId().equals(patientId)).orElseThrow(() -> ApiException.notFound("Appointment", id));
        if (a.getStatus() != Appointment.Status.BOOKED) throw ApiException.conflict("bad-state", "Only booked appointments can be cancelled here");
        var done = appointments.transition(id, Appointment.Status.CANCELLED);
        return new Row(done, name(staff.byIds(List.of(done.getPractitionerId())), done));
    }

    private static String name(Map<UUID, StaffDirectory.Staff> names, Appointment a) {
        var s = names.get(a.getPractitionerId());
        return s == null ? null : s.fullName();
    }
}
