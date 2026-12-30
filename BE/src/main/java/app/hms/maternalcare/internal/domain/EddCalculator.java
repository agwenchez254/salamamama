package app.hms.maternalcare.internal.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Dating helpers. Naegele: EDD = LMP + 280 days. Ultrasound dating, when supplied, overrides LMP. */
public final class EddCalculator {
    public static final int TERM_DAYS = 280;
    private EddCalculator() {}

    public static LocalDate fromLmp(LocalDate lmp) { return lmp.plusDays(TERM_DAYS); }

    /** Gestational age in completed days on the given date (negative = before conception window). */
    public static int gestationalDays(LocalDate edd, LocalDate on) { return TERM_DAYS - (int) ChronoUnit.DAYS.between(on, edd); }

    public static String format(int days) { return (days / 7) + "w+" + (days % 7) + "d"; }
}
