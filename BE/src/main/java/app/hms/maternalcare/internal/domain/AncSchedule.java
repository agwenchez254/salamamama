package app.hms.maternalcare.internal.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** WHO 2016 eight-contact ANC model (weeks of gestation). Local MoH schedule overrides: TODO configurable. */
public final class AncSchedule {
    public static final int[] CONTACT_WEEKS = {12, 20, 26, 30, 34, 36, 38, 40};
    public record Contact(int number, LocalDate date, int week) {}
    private AncSchedule() {}

    /** Contacts whose target week has not yet passed on {@code today}; the first is never scheduled before today. */
    public static List<Contact> plan(LocalDate edd, LocalDate today) {
        LocalDate lmpEquivalent = edd.minusDays(EddCalculator.TERM_DAYS);
        int gaWeeks = EddCalculator.gestationalDays(edd, today) / 7;
        List<Contact> out = new ArrayList<>();
        for (int i = 0; i < CONTACT_WEEKS.length; i++) {
            int w = CONTACT_WEEKS[i];
            if (w < gaWeeks) continue;
            LocalDate d = lmpEquivalent.plusWeeks(w);
            out.add(new Contact(i + 1, d.isBefore(today) ? today : d, w));
        }
        return out;
    }
}
