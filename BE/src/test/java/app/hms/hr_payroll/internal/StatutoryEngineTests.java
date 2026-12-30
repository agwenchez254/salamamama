package app.hms.hr_payroll.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Exercises the engine mechanics with a self-contained test rule set (NOT a statement of current Kenyan law). */
class StatutoryEngineTests {
    private static RuleSet rules() {
        var r = new RuleSet();
        r.setPersonalRelief(new BigDecimal("2400"));
        r.setNssfRate(new BigDecimal("0.06")); r.setNssfLel(new BigDecimal("8000")); r.setNssfUel(new BigDecimal("72000"));
        r.setShifRate(new BigDecimal("0.0275")); r.setShifMin(new BigDecimal("300"));
        r.setAhlRate(new BigDecimal("0.015"));
        r.setNssfDeductible(true); r.setShifDeductible(true); r.setAhlDeductible(true);
        r.getBands().add(new RuleSet.PayeBand((short) 1, new BigDecimal("24000"), new BigDecimal("0.10")));
        r.getBands().add(new RuleSet.PayeBand((short) 2, new BigDecimal("32333"), new BigDecimal("0.25")));
        r.getBands().add(new RuleSet.PayeBand((short) 3, new BigDecimal("500000"), new BigDecimal("0.30")));
        r.getBands().add(new RuleSet.PayeBand((short) 4, null, new BigDecimal("0.35")));
        return r;
    }

    @Test
    void withoutAllowancesIgnoresAllowances() {
        var res = StatutoryEngine.compute(rules(), false, new BigDecimal("50000"), List.of(new StatutoryEngine.Allowance(new BigDecimal("10000"), true)));
        assertThat(res.gross()).isEqualByComparingTo("50000.00");
        assertThat(res.allowances()).isEqualByComparingTo("0");
    }

    @Test
    void withAllowancesAddsToGrossAndNetBalances() {
        var res = StatutoryEngine.compute(rules(), true, new BigDecimal("50000"), List.of(new StatutoryEngine.Allowance(new BigDecimal("10000"), true)));
        assertThat(res.gross()).isEqualByComparingTo("60000.00");
        assertThat(res.net()).isEqualByComparingTo(res.gross().subtract(res.paye()).subtract(res.nssf()).subtract(res.shif()).subtract(res.ahl()));
    }

    @Test
    void knownCase() {
        // gross 50,000: NSSF 3,000; SHIF 1,375; AHL 750; taxable 44,875
        // tax: 24,000*10% + 8,333*25% + 12,542*30% = 2,400 + 2,083.25 + 3,762.60 = 8,245.85; PAYE = 8,245.85 - 2,400 = 5,845.85
        var res = StatutoryEngine.compute(rules(), false, new BigDecimal("50000"), List.of());
        assertThat(res.nssf()).isEqualByComparingTo("3000.00");
        assertThat(res.shif()).isEqualByComparingTo("1375.00");
        assertThat(res.ahl()).isEqualByComparingTo("750.00");
        assertThat(res.taxablePay()).isEqualByComparingTo("44875.00");
        assertThat(res.paye()).isEqualByComparingTo("5845.85");
    }

    @Test
    void shifMinimumAppliesAndReliefNeverGoesNegative() {
        var res = StatutoryEngine.compute(rules(), false, new BigDecimal("5000"), List.of());
        assertThat(res.shif()).isEqualByComparingTo("300.00");   // 2.75% of 5,000 = 137.50 < minimum
        assertThat(res.paye()).isEqualByComparingTo("0.00");
        assertThat(res.net()).isPositive();
    }

    @Test
    void nssfCappedAtUpperEarningsLimit() {
        var res = StatutoryEngine.compute(rules(), false, new BigDecimal("200000"), List.of());
        assertThat(res.nssf()).isEqualByComparingTo("4320.00");   // 6% of 72,000
    }

    @Test
    void nonTaxableAllowanceRaisesGrossButNotTaxableBase() {
        var taxable = StatutoryEngine.compute(rules(), true, new BigDecimal("50000"), List.of(new StatutoryEngine.Allowance(new BigDecimal("10000"), true)));
        var exempt = StatutoryEngine.compute(rules(), true, new BigDecimal("50000"), List.of(new StatutoryEngine.Allowance(new BigDecimal("10000"), false)));
        assertThat(exempt.gross()).isEqualByComparingTo(taxable.gross());
        assertThat(exempt.paye()).isLessThan(taxable.paye());
    }
}
