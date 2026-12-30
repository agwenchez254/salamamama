package app.hms.maternalcare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.hms.maternalcare.internal.domain.AncSchedule;
import app.hms.maternalcare.internal.domain.EddCalculator;
import app.hms.maternalcare.internal.domain.EpdsScorer;
import app.hms.maternalcare.internal.domain.PostpartumType;
import app.hms.maternalcare.internal.domain.RedFlagEvaluator;
import app.hms.maternalcare.internal.domain.RiskFlag;
import app.hms.maternalcare.internal.domain.Severity;
import app.hms.shared.web.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ClinicalRulesTests {

    @Test
    void naegeleAddsTwoHundredEightyDays() {
        assertThat(EddCalculator.fromLmp(LocalDate.of(2026, 1, 1))).isEqualTo(LocalDate.of(2026, 10, 8));
    }

    @Test
    void gestationalAgeCountsBackFromEdd() {
        LocalDate edd = LocalDate.of(2026, 10, 8);
        assertThat(EddCalculator.gestationalDays(edd, LocalDate.of(2026, 1, 1))).isZero();
        assertThat(EddCalculator.gestationalDays(edd, edd)).isEqualTo(280);
        assertThat(EddCalculator.format(94)).isEqualTo("13w+3d");
    }

    @Test
    void ancPlanSkipsContactsAlreadyPassedAndNeverSchedulesInThePast() {
        LocalDate today = LocalDate.of(2026, 6, 1);
        LocalDate edd = today.plusDays(280 - 21 * 7);                 // 21 weeks pregnant today
        var plan = AncSchedule.plan(edd, today);
        assertThat(plan).extracting(AncSchedule.Contact::week).containsExactly(26, 30, 34, 36, 38, 40);
        assertThat(plan.get(0).number()).isEqualTo(3);                 // WHO contact numbering is preserved
        assertThat(plan).allSatisfy(c -> assertThat(c.date()).isAfterOrEqualTo(today));
    }

    @Test
    void ancPlanForEarlyBookingHasAllEightContacts() {
        LocalDate today = LocalDate.of(2026, 6, 1);
        assertThat(AncSchedule.plan(today.plusDays(280 - 8 * 7), today)).hasSize(8);
    }

    @Test
    void epdsThresholdsAndSelfHarmOverride() {
        short[] low = {0, 0, 1, 0, 0, 1, 0, 0, 0, 0};
        short[] elevated = {1, 1, 1, 1, 1, 1, 1, 1, 2, 0};            // 10, item 10 = 0
        short[] high = {2, 2, 2, 2, 1, 1, 1, 1, 1, 0};                // 13, item 10 = 0
        short[] selfHarm = {0, 0, 0, 0, 0, 0, 0, 0, 0, 1};            // total 1 but item 10 positive

        assertThat(EpdsScorer.score(low, 10, 13).risk()).isEqualTo(EpdsScorer.Risk.LOW);
        assertThat(EpdsScorer.score(low, 10, 13).needsEscalation()).isFalse();
        assertThat(EpdsScorer.score(elevated, 10, 13).risk()).isEqualTo(EpdsScorer.Risk.ELEVATED);
        assertThat(EpdsScorer.score(elevated, 10, 13).needsReferral()).isFalse();
        assertThat(EpdsScorer.score(high, 10, 13).risk()).isEqualTo(EpdsScorer.Risk.HIGH);
        assertThat(EpdsScorer.score(high, 10, 13).needsReferral()).isTrue();

        var urgent = EpdsScorer.score(selfHarm, 10, 13);
        assertThat(urgent.risk()).isEqualTo(EpdsScorer.Risk.URGENT);
        assertThat(urgent.severity()).isEqualTo(Severity.EMERGENT);
        assertThat(urgent.selfHarm()).isTrue();
    }

    @Test
    void epdsRejectsBadInput() {
        assertThatThrownBy(() -> EpdsScorer.score(new short[9], 10, 13)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> EpdsScorer.score(new short[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 4}, 10, 13)).isInstanceOf(ApiException.class);
    }

    @Test
    void bloodPressureTiers() {
        assertThat(RedFlagEvaluator.bloodPressure(118, 76)).isEmpty();
        var raised = RedFlagEvaluator.bloodPressure(145, 92).orElseThrow();
        assertThat(raised.severity()).isEqualTo(Severity.URGENT);
        var severe = RedFlagEvaluator.bloodPressure(165, 112).orElseThrow();
        assertThat(severe.severity()).isEqualTo(Severity.EMERGENT);
        assertThat(severe.riskFlag()).isEqualTo(RiskFlag.PREECLAMPSIA_RISK);
        assertThat(RedFlagEvaluator.bloodPressure(120, 110)).get().extracting(RedFlagEvaluator.Flag::severity).isEqualTo(Severity.EMERGENT);
    }

    @Test
    void numericRulesHandleUnitConversion() {
        assertThat(RedFlagEvaluator.numeric(RedFlagEvaluator.LOINC_HEMOGLOBIN, new BigDecimal("6.5"), "g/dL").orElseThrow().severity()).isEqualTo(Severity.EMERGENT);
        assertThat(RedFlagEvaluator.numeric(RedFlagEvaluator.LOINC_HEMOGLOBIN, new BigDecimal("65"), "g/L").orElseThrow().severity()).isEqualTo(Severity.EMERGENT);
        assertThat(RedFlagEvaluator.numeric(RedFlagEvaluator.LOINC_HEMOGLOBIN, new BigDecimal("12.0"), "g/dL")).isEmpty();
        assertThat(RedFlagEvaluator.numeric(RedFlagEvaluator.LOINC_FASTING_GLUCOSE, new BigDecimal("5.3"), "mmol/L")).isPresent();   // ≈95 mg/dL
        assertThat(RedFlagEvaluator.numeric(RedFlagEvaluator.LOINC_FASTING_GLUCOSE, new BigDecimal("80"), "mg/dL")).isEmpty();
        assertThat(RedFlagEvaluator.numeric(RedFlagEvaluator.LOINC_FETAL_HEART_RATE, new BigDecimal("100"), "/min").orElseThrow().severity()).isEqualTo(Severity.URGENT);
        assertThat(RedFlagEvaluator.numeric(RedFlagEvaluator.LOINC_FETAL_HEART_RATE, BigDecimal.ZERO, "/min").orElseThrow().severity()).isEqualTo(Severity.EMERGENT);
        assertThat(RedFlagEvaluator.numeric(RedFlagEvaluator.LOINC_BODY_TEMP, new BigDecimal("38.4"), "Cel")).isPresent();
    }

    @Test
    void postpartumLochiaAndWoundRules() {
        assertThat(RedFlagEvaluator.lochia("HEAVY").orElseThrow().severity()).isEqualTo(Severity.EMERGENT);
        assertThat(RedFlagEvaluator.lochia("NORMAL")).isEmpty();
        assertThat(RedFlagEvaluator.wound("DEHISCED").orElseThrow().severity()).isEqualTo(Severity.URGENT);
        assertThat(RedFlagEvaluator.wound(null)).isEmpty();
    }

    @Test
    void postpartumSchedule() {
        Instant born = Instant.parse("2026-03-01T08:00:00Z");
        assertThat(PostpartumType.H24.dueAt(born)).isEqualTo(Instant.parse("2026-03-02T08:00:00Z"));
        assertThat(PostpartumType.W6.dueAt(born)).isEqualTo(Instant.parse("2026-04-12T08:00:00Z"));
        assertThat(PostpartumType.H72.windowEnd(born)).isAfter(PostpartumType.H72.dueAt(born));
        assertThat(PostpartumType.W2.missedAfter(born)).isAfter(PostpartumType.W2.windowEnd(born));
    }
}
