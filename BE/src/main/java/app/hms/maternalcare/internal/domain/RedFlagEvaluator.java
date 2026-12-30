package app.hms.maternalcare.internal.domain;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Threshold-based red-flag rules (clinical decision support). Thresholds are defaults drawn from WHO/ACOG-style
 * guidance and MUST be reviewed against current Kenya MoH maternal guidelines before production use.
 * LOINC codes: verify against the licensed LOINC release in use.
 */
public final class RedFlagEvaluator {
    public static final String LOINC_SYSTOLIC = "8480-6";
    public static final String LOINC_DIASTOLIC = "8462-4";
    public static final String LOINC_BP_PANEL = "85354-9";
    public static final String LOINC_HEMOGLOBIN = "718-7";
    public static final String LOINC_FASTING_GLUCOSE = "1558-6";
    public static final String LOINC_FETAL_HEART_RATE = "55283-6";
    public static final String LOINC_BODY_TEMP = "8310-5";
    public static final String LOINC_HEART_RATE = "8867-4";
    public static final String LOINC_BODY_WEIGHT = "29463-7";
    public static final String LOINC_EPDS = "71354-5";

    public record Flag(Severity severity, String reason, RiskFlag riskFlag) {}
    private RedFlagEvaluator() {}

    public static Optional<Flag> bloodPressure(int systolic, int diastolic) {
        if (systolic >= 160 || diastolic >= 110) {
            return Optional.of(new Flag(Severity.EMERGENT, "Severe-range blood pressure " + systolic + "/" + diastolic + " mmHg", RiskFlag.PREECLAMPSIA_RISK));
        }
        if (systolic >= 140 || diastolic >= 90) {
            return Optional.of(new Flag(Severity.URGENT, "Raised blood pressure " + systolic + "/" + diastolic + " mmHg", RiskFlag.GESTATIONAL_HYPERTENSION));
        }
        return Optional.empty();
    }

    /** Evaluates a single numeric observation; unit is a UCUM string. */
    public static Optional<Flag> numeric(String loinc, BigDecimal value, String unit) {
        double v = value.doubleValue();
        return switch (loinc) {
            case LOINC_HEMOGLOBIN -> {
                double gdl = "g/L".equals(unit) ? v / 10.0 : v;
                if (gdl < 7.0) yield Optional.of(new Flag(Severity.EMERGENT, "Severe anaemia (Hb " + gdl + " g/dL)", RiskFlag.SEVERE_ANAEMIA));
                if (gdl < 11.0) yield Optional.of(new Flag(Severity.ROUTINE, "Anaemia (Hb " + gdl + " g/dL)", null));
                yield Optional.empty();
            }
            case LOINC_FASTING_GLUCOSE -> {
                double mgdl = "mmol/L".equals(unit) ? v * 18.016 : v;
                if (mgdl >= 126) yield Optional.of(new Flag(Severity.URGENT, "Fasting glucose in diabetic range", RiskFlag.GDM_RISK));
                if (mgdl >= 92) yield Optional.of(new Flag(Severity.ROUTINE, "Fasting glucose at or above gestational diabetes threshold", RiskFlag.GDM_RISK));
                yield Optional.empty();
            }
            case LOINC_FETAL_HEART_RATE -> {
                if (v == 0) yield Optional.of(new Flag(Severity.EMERGENT, "Fetal heart rate not detected", RiskFlag.ABNORMAL_FETAL_HEART_RATE));
                if (v < 110 || v > 160) yield Optional.of(new Flag(Severity.URGENT, "Abnormal fetal heart rate " + v + " bpm", RiskFlag.ABNORMAL_FETAL_HEART_RATE));
                yield Optional.empty();
            }
            case LOINC_BODY_TEMP -> v >= 38.0 ? Optional.of(new Flag(Severity.URGENT, "Maternal fever " + v + " °C (screen for sepsis)", null)) : Optional.empty();
            case LOINC_HEART_RATE -> v >= 120 ? Optional.of(new Flag(Severity.URGENT, "Maternal tachycardia " + v + " bpm", null)) : Optional.empty();
            default -> Optional.empty();
        };
    }

    public static Optional<Flag> lochia(String lochia) {
        return switch (lochia == null ? "" : lochia) {
            case "HEAVY" -> Optional.of(new Flag(Severity.EMERGENT, "Heavy postpartum bleeding reported", null));
            case "FOUL_SMELLING" -> Optional.of(new Flag(Severity.URGENT, "Foul-smelling lochia (possible endometritis)", null));
            default -> Optional.empty();
        };
    }

    public static Optional<Flag> wound(String wound) {
        return switch (wound == null ? "" : wound) {
            case "INFECTED" -> Optional.of(new Flag(Severity.URGENT, "Surgical/perineal wound infection", null));
            case "DEHISCED" -> Optional.of(new Flag(Severity.URGENT, "Wound dehiscence", null));
            default -> Optional.empty();
        };
    }
}
