package app.hms.hr_payroll.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Pure monthly Kenya statutory calculation driven by a versioned {@link RuleSet}. No I/O, fully unit-tested.
 * UNVERIFIED defaults: pensionable pay is taken as gross; employer AHL equals the employee rate; SHIF is levied on gross;
 * insurance/pension/mortgage reliefs are not modelled (TODO). A rule set must be attested before use.
 */
public final class StatutoryEngine {
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private StatutoryEngine() {}

    public record Allowance(BigDecimal amount, boolean taxable) {}

    public record Result(BigDecimal basic, BigDecimal allowances, BigDecimal gross, BigDecimal nssf, BigDecimal shif, BigDecimal ahl,
                         BigDecimal taxablePay, BigDecimal taxCharged, BigDecimal personalRelief, BigDecimal paye, BigDecimal net,
                         BigDecimal employerNssf, BigDecimal employerAhl) {}

    /** {@code withAllowances=false} implements the "Without Allowances" profile: basic salary only, allowances ignored. */
    public static Result compute(RuleSet r, boolean withAllowances, BigDecimal basic, List<Allowance> allowances) {
        BigDecimal allowanceTotal = ZERO, taxableAllowances = ZERO;
        if (withAllowances) {
            for (var a : allowances) {
                allowanceTotal = allowanceTotal.add(a.amount());
                if (a.taxable()) taxableAllowances = taxableAllowances.add(a.amount());
            }
        }
        BigDecimal gross = money(basic.add(allowanceTotal));
        BigDecimal taxableGross = money(basic.add(taxableAllowances));

        BigDecimal nssfBase = gross.min(r.getNssfUel());
        BigDecimal nssf = money(nssfBase.multiply(r.getNssfRate()));
        BigDecimal shif = money(gross.multiply(r.getShifRate()).max(r.getShifMin()));
        BigDecimal ahl = money(gross.multiply(r.getAhlRate()));

        BigDecimal taxable = taxableGross;
        if (r.isNssfDeductible()) taxable = taxable.subtract(nssf);
        if (r.isShifDeductible()) taxable = taxable.subtract(shif);
        if (r.isAhlDeductible()) taxable = taxable.subtract(ahl);
        taxable = money(taxable.max(ZERO));

        BigDecimal charged = tax(r, taxable);
        BigDecimal relief = charged.signum() == 0 ? ZERO : r.getPersonalRelief().min(charged);
        BigDecimal paye = money(charged.subtract(relief).max(ZERO));
        BigDecimal net = money(gross.subtract(paye).subtract(nssf).subtract(shif).subtract(ahl));
        return new Result(money(basic), money(allowanceTotal), gross, nssf, shif, ahl, taxable, charged, relief, paye, net, nssf, ahl);
    }

    private static BigDecimal tax(RuleSet r, BigDecimal taxable) {
        BigDecimal tax = ZERO, lower = ZERO;
        for (var band : r.getBands()) {
            BigDecimal upper = band.upperLimit();
            if (taxable.compareTo(lower) <= 0) break;
            BigDecimal top = upper == null ? taxable : taxable.min(upper);
            tax = tax.add(top.subtract(lower).multiply(band.rate()));
            if (upper == null) break;
            lower = upper;
        }
        return money(tax);
    }

    private static BigDecimal money(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }
}
