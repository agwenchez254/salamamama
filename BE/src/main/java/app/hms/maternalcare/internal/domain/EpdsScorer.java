package app.hms.maternalcare.internal.domain;

import app.hms.shared.web.ApiException;

/**
 * Edinburgh Postnatal Depression Scale. Inputs are the ten item scores (0-3) as printed on the form
 * (reverse-scored items already mapped). Result is decision support for clinician review, not a diagnosis.
 * LOINC 71354-5 = EPDS total score.
 */
public final class EpdsScorer {
    public enum Risk { LOW, ELEVATED, HIGH, URGENT }
    public record Result(int total, boolean selfHarm, Risk risk) {
        public boolean needsEscalation() { return risk != Risk.LOW; }
        public Severity severity() { return risk == Risk.URGENT ? Severity.EMERGENT : Severity.URGENT; }
        public boolean needsReferral() { return risk == Risk.HIGH || risk == Risk.URGENT; }
    }
    private EpdsScorer() {}

    public static Result score(short[] answers, int threshold, int highThreshold) {
        if (answers == null || answers.length != 10) throw ApiException.unprocessable("epds-items", "EPDS requires exactly 10 answers");
        int total = 0;
        for (short a : answers) {
            if (a < 0 || a > 3) throw ApiException.unprocessable("epds-range", "Each EPDS answer must be between 0 and 3");
            total += a;
        }
        boolean selfHarm = answers[9] > 0;
        Risk risk = selfHarm ? Risk.URGENT : total >= highThreshold ? Risk.HIGH : total >= threshold ? Risk.ELEVATED : Risk.LOW;
        return new Result(total, selfHarm, risk);
    }
}
