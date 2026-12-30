package app.hms.appointment.internal;

import app.hms.auth.StaffDirectory;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.web.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Weekly duty roster, off days and free-slot computation. Every lookup is scoped to the caller's facility; a row from another
 * facility is reported as not found.
 */
@Service
public class RosterService {
    public record Window(Instant start, Instant end) {
        boolean contains(Instant s, Instant e) { return !s.isBefore(start) && !e.isAfter(end); }
    }
    public record ShiftRow(DutyShift shift, StaffDirectory.Staff staff) {}
    public record OffRow(DutyOff off, StaffDirectory.Staff staff) {}
    public record OnDuty(StaffDirectory.Staff staff, List<Window> windows) {}

    private final DutyShiftRepository shifts;
    private final DutyOffRepository offs;
    private final AppointmentRepository appointments;
    private final StaffDirectory staff;
    private final ZoneId zone;

    RosterService(DutyShiftRepository shifts, DutyOffRepository offs, AppointmentRepository appointments, StaffDirectory staff,
                  @Value("${hms.roster.zone:Africa/Nairobi}") String zone) {
        this.shifts = shifts; this.offs = offs; this.appointments = appointments; this.staff = staff; this.zone = ZoneId.of(zone);
    }

    public ZoneId zone() { return zone; }

    static UUID facility() {
        UUID f = CurrentUser.require().facilityId();
        if (f == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        return f;
    }

    // ---------- shifts ----------

    @Transactional(readOnly = true)
    public List<ShiftRow> shifts(UUID userId) {
        UUID f = facility();
        var rows = userId == null ? shifts.findByFacilityIdOrderByDayOfWeekAscStartMinuteAsc(f)
                : shifts.findByFacilityIdAndUserIdOrderByDayOfWeekAscStartMinuteAsc(f, userId);
        Map<UUID, StaffDirectory.Staff> names = staff.byIds(rows.stream().map(DutyShift::getUserId).distinct().toList());
        return rows.stream().map(s -> new ShiftRow(s, names.get(s.getUserId()))).toList();
    }

    @Transactional
    public ShiftRow addShift(UUID userId, int dayOfWeek, LocalTime start, LocalTime end) {
        UUID f = facility();
        var person = clinicianOf(userId, f);
        if (dayOfWeek < 1 || dayOfWeek > 7) throw ApiException.unprocessable("day", "dayOfWeek must be 1 (Monday) to 7 (Sunday)");
        if (!end.isAfter(start) || end.toSecondOfDay() / 60 == start.toSecondOfDay() / 60) throw ApiException.unprocessable("window", "End time must be after start time");
        for (DutyShift other : shifts.findByUserIdAndDayOfWeek(userId, (short) dayOfWeek)) {
            if (start.toSecondOfDay() / 60 < other.getEndMinute() && end.toSecondOfDay() / 60 > other.getStartMinute()) {
                throw ApiException.conflict("shift-overlap", "This overlaps another shift on the same day");
            }
        }
        var s = new DutyShift();
        s.setId(UUID.randomUUID());
        s.setFacilityId(f);
        s.setUserId(userId);
        s.setDayOfWeek((short) dayOfWeek);
        s.setStartMinute((short) (start.toSecondOfDay() / 60));
        s.setEndMinute((short) (end.toSecondOfDay() / 60));
        s.setCreatedBy(CurrentUser.require().id());
        shifts.save(s);
        return new ShiftRow(s, person);
    }

    @Transactional
    public void deleteShift(UUID id) {
        var s = shifts.findById(id).filter(x -> x.getFacilityId().equals(facility())).orElseThrow(() -> ApiException.notFound("Shift", id));
        shifts.delete(s);
    }

    // ---------- off days ----------

    @Transactional(readOnly = true)
    public List<OffRow> offDays(UUID userId, LocalDate from, LocalDate to) {
        UUID f = facility();
        LocalDate lo = from != null ? from : LocalDate.now(zone);
        LocalDate hi = to != null ? to : lo.plusDays(365);
        var rows = offs.find(f, userId, lo, hi);
        Map<UUID, StaffDirectory.Staff> names = staff.byIds(rows.stream().map(DutyOff::getUserId).distinct().toList());
        return rows.stream().map(o -> new OffRow(o, names.get(o.getUserId()))).toList();
    }

    @Transactional
    public OffRow addOffDay(UUID userId, LocalDate date, String reason) {
        UUID f = facility();
        var person = clinicianOf(userId, f);
        if (offs.existsByUserIdAndOffDate(userId, date)) throw ApiException.conflict("off-day-exists", "That day is already marked off");
        var o = new DutyOff();
        o.setId(UUID.randomUUID());
        o.setFacilityId(f);
        o.setUserId(userId);
        o.setOffDate(date);
        o.setReason(reason == null || reason.isBlank() ? null : reason.trim());
        o.setCreatedBy(CurrentUser.require().id());
        offs.save(o);
        return new OffRow(o, person);
    }

    @Transactional
    public void deleteOffDay(UUID id) {
        var o = offs.findById(id).filter(x -> x.getFacilityId().equals(facility())).orElseThrow(() -> ApiException.notFound("Off day", id));
        offs.delete(o);
    }

    // ---------- availability ----------

    /** Duty windows (as instants) for one practitioner on one local date: empty when off or no shift. */
    @Transactional(readOnly = true)
    public List<Window> windows(UUID facilityId, UUID userId, LocalDate date) {
        if (offs.existsByFacilityIdAndUserIdAndOffDate(facilityId, userId, date)) return List.of();
        List<Window> out = new ArrayList<>();
        for (DutyShift s : shifts.findByUserIdAndDayOfWeek(userId, (short) date.getDayOfWeek().getValue())) {
            if (!s.getFacilityId().equals(facilityId)) continue;
            out.add(new Window(date.atStartOfDay(zone).plusMinutes(s.getStartMinute()).toInstant(), date.atStartOfDay(zone).plusMinutes(s.getEndMinute()).toInstant()));
        }
        out.sort(Comparator.comparing(Window::start));
        return out;
    }

    @Transactional(readOnly = true)
    public List<OnDuty> onDuty(LocalDate date) {
        UUID f = facility();
        var offUsers = offs.findByFacilityIdAndOffDate(f, date).stream().map(DutyOff::getUserId).collect(java.util.stream.Collectors.toSet());
        Map<UUID, List<DutyShift>> byUser = new java.util.LinkedHashMap<>();
        for (DutyShift s : shifts.findByFacilityIdAndDayOfWeek(f, (short) date.getDayOfWeek().getValue())) {
            if (!offUsers.contains(s.getUserId())) byUser.computeIfAbsent(s.getUserId(), k -> new ArrayList<>()).add(s);
        }
        Map<UUID, StaffDirectory.Staff> names = staff.byIds(byUser.keySet());
        List<OnDuty> out = new ArrayList<>();
        for (var e : byUser.entrySet()) {
            var person = names.get(e.getKey());
            if (person == null || !person.role().isClinical() || !f.equals(person.facilityId())) continue;
            var ws = e.getValue().stream()
                    .map(s -> new Window(date.atStartOfDay(zone).plusMinutes(s.getStartMinute()).toInstant(), date.atStartOfDay(zone).plusMinutes(s.getEndMinute()).toInstant()))
                    .sorted(Comparator.comparing(Window::start)).toList();
            out.add(new OnDuty(person, ws));
        }
        out.sort(Comparator.comparing(o -> o.staff().fullName()));
        return out;
    }

    @Transactional(readOnly = true)
    public List<Window> freeSlots(UUID practitionerId, LocalDate date, int minutes) {
        if (minutes < 10 || minutes > 120) throw ApiException.unprocessable("minutes", "Slot length must be 10 to 120 minutes");
        UUID f = facility();
        clinicianOf(practitionerId, f);
        Instant now = Instant.now();
        List<Window> slots = new ArrayList<>();
        for (Window w : windows(f, practitionerId, date)) {
            var taken = appointments.blockingFor(practitionerId, w.start(), w.end());
            for (Instant s = w.start(); !s.plusSeconds(minutes * 60L).isAfter(w.end()); s = s.plusSeconds(minutes * 60L)) {
                Instant e = s.plusSeconds(minutes * 60L);
                final Instant ss = s;
                if (s.isBefore(now)) continue;
                if (taken.stream().anyMatch(a -> a.getStartAt().isBefore(e) && a.getEndAt().isAfter(ss))) continue;
                slots.add(new Window(s, e));
            }
        }
        return slots;
    }

    /** 422 unless [start, end) sits inside one of the practitioner's duty windows on its local date. */
    @Transactional(readOnly = true)
    public void requireOnDuty(UUID facilityId, UUID practitionerId, Instant start, Instant end) {
        LocalDate date = start.atZone(zone).toLocalDate();
        boolean ok = windows(facilityId, practitionerId, date).stream().anyMatch(w -> w.contains(start, end));
        if (!ok) throw ApiException.unprocessable("outside-duty-hours", "That doctor is not on duty at the chosen time");
    }

    /** The clinician must exist, be enabled, be clinical and work in this facility; otherwise 404 (no cross-facility hints). */
    public StaffDirectory.Staff clinicianOf(UUID userId, UUID facilityId) {
        return staff.clinician(userId).filter(p -> facilityId.equals(p.facilityId())).orElseThrow(() -> ApiException.notFound("Practitioner", userId));
    }
}
