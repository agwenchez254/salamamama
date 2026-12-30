package app.hms.appointment.internal;

import app.hms.patient.PatientAccess;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** "My patients" and "my schedule" for the signed-in clinician. Facility-scoped; never exposes national ids. */
@Service
public class ClinicianViewService {
    public enum Scope { TODAY, UPCOMING, ATTENDED }
    public record PatientRow(UUID patientId, String patientName, Instant lastVisitAt, Appointment next, long visits) {}
    public record ApptRow(Appointment appointment, String patientName) {}
    public record Schedule(LocalDate date, List<RosterService.Window> shifts, List<ApptRow> appointments) {}

    private static final int MAX = 200;

    private final AppointmentRepository repo;
    private final RosterService roster;
    private final PatientAccess patients;

    ClinicianViewService(AppointmentRepository repo, RosterService roster, PatientAccess patients) {
        this.repo = repo; this.roster = roster; this.patients = patients;
    }

    @Transactional(readOnly = true)
    public List<PatientRow> patients(Scope scope, String q) {
        var me = CurrentUser.require();
        UUID f = RosterService.facility();
        Instant now = Instant.now();

        // Who I have attended before: past completed or checked-in appointments, plus encounters I opened or started.
        Map<UUID, long[]> count = new HashMap<>();      // patient -> visits
        Map<UUID, Instant> last = new HashMap<>();
        for (Appointment a : repo.attendedBy(f, me.id(), now)) {
            count.computeIfAbsent(a.getPatientId(), k -> new long[1])[0]++;
            last.merge(a.getPatientId(), a.getStartAt(), (x, y) -> x.isAfter(y) ? x : y);
        }
        for (var h : patients.handledBy(me.id(), f)) {
            count.computeIfAbsent(h.patientId(), k -> new long[1])[0] += h.visits();
            if (h.lastAt() != null) last.merge(h.patientId(), h.lastAt(), (x, y) -> x.isAfter(y) ? x : y);
        }

        // My next booked appointment per patient (soonest at or after now).
        Map<UUID, Appointment> next = new LinkedHashMap<>();
        for (Appointment a : repo.blockingFor(me.id(), now, now.plus(Duration.ofDays(30)))) next.putIfAbsent(a.getPatientId(), a);

        Set<UUID> ids = new HashSet<>();
        switch (scope) {
            case ATTENDED -> ids.addAll(count.keySet());
            case UPCOMING -> ids.addAll(next.keySet());
            case TODAY -> {
                var day = LocalDate.now(roster.zone());
                Instant from = day.atStartOfDay(roster.zone()).toInstant();
                Instant to = day.plusDays(1).atStartOfDay(roster.zone()).toInstant();
                for (Appointment a : repo.forPractitioner(f, me.id(), from, to)) if (a.getStatus().blocksSlot()) ids.add(a.getPatientId());
            }
        }

        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<PatientRow> rows = new ArrayList<>();
        for (UUID id : ids) {
            var p = patients.lookup(id);
            if (!f.equals(p.facilityId())) continue;
            String name = (p.givenName() + " " + p.familyName()).trim();
            if (!needle.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(needle)) continue;
            long[] c = count.get(id);
            rows.add(new PatientRow(id, name, last.get(id), next.get(id), c == null ? 0 : c[0]));
        }
        Comparator<PatientRow> order = scope == Scope.ATTENDED
                ? Comparator.comparing(PatientRow::lastVisitAt, Comparator.nullsLast(Comparator.reverseOrder()))
                : Comparator.comparing((PatientRow r) -> r.next() == null ? null : r.next().getStartAt(), Comparator.nullsLast(Comparator.naturalOrder()));
        rows.sort(order.thenComparing(PatientRow::patientName));
        return rows.size() > MAX ? rows.subList(0, MAX) : rows;
    }

    @Transactional(readOnly = true)
    public Schedule schedule(LocalDate date) {
        var me = CurrentUser.require();
        UUID f = RosterService.facility();
        if (date == null) throw ApiException.badRequest("date", "date is required");
        var zone = roster.zone();
        var shifts = roster.windows(f, me.id(), date);
        var appts = repo.forPractitioner(f, me.id(), date.atStartOfDay(zone).toInstant(), date.plusDays(1).atStartOfDay(zone).toInstant());
        Map<UUID, String> names = new HashMap<>();
        for (Appointment a : appts) names.computeIfAbsent(a.getPatientId(), id -> {
            var p = patients.lookup(id);
            return (p.givenName() + " " + p.familyName()).trim();
        });
        return new Schedule(date, shifts, appts.stream().map(a -> new ApptRow(a, names.get(a.getPatientId()))).toList());
    }
}
