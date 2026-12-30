package app.hms.hr_payroll.internal;

import app.hms.hr_payroll.AccountingJournalPort;
import app.hms.hr_payroll.AccountingJournalPort.Side;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the balanced summary journal for a batch. Account codes are logical names mapped to the chart of accounts by the accounting
 * adapter; no per-employee data leaves the HMS.
 * Dr Salaries & wages (gross) + Dr Employer statutory costs / Cr PAYE payable, NSSF/SHIF/AHL payable (employee + employer) / Cr Net pay clearing.
 */
final class JournalFactory {
    private JournalFactory() {}

    static List<AccountingJournalPort.Line> lines(PayrollBatch b) {
        BigDecimal gross = BigDecimal.ZERO, paye = BigDecimal.ZERO, nssf = BigDecimal.ZERO, shif = BigDecimal.ZERO, ahl = BigDecimal.ZERO,
                eNssf = BigDecimal.ZERO, eAhl = BigDecimal.ZERO, net = BigDecimal.ZERO;
        for (var l : b.getLines()) {
            gross = gross.add(l.getGross()); paye = paye.add(l.getPaye()); nssf = nssf.add(l.getNssf()); shif = shif.add(l.getShif());
            ahl = ahl.add(l.getAhl()); eNssf = eNssf.add(l.getEmployerNssf()); eAhl = eAhl.add(l.getEmployerAhl()); net = net.add(l.getNet());
        }
        var out = new ArrayList<AccountingJournalPort.Line>();
        out.add(new AccountingJournalPort.Line("SALARIES_AND_WAGES", Side.DEBIT, gross, "Gross pay " + b.getPeriod()));
        out.add(new AccountingJournalPort.Line("EMPLOYER_STATUTORY_COSTS", Side.DEBIT, eNssf.add(eAhl), "Employer NSSF + AHL"));
        out.add(new AccountingJournalPort.Line("PAYE_PAYABLE", Side.CREDIT, paye, "PAYE"));
        out.add(new AccountingJournalPort.Line("NSSF_PAYABLE", Side.CREDIT, nssf.add(eNssf), "NSSF employee + employer"));
        out.add(new AccountingJournalPort.Line("SHIF_PAYABLE", Side.CREDIT, shif, "SHIF"));
        out.add(new AccountingJournalPort.Line("AHL_PAYABLE", Side.CREDIT, ahl.add(eAhl), "AHL employee + employer"));
        out.add(new AccountingJournalPort.Line("NET_PAY_CLEARING", Side.CREDIT, net, "Net pay to bank"));
        return out;
    }

    /** Stored as the outbox payload (simple, versioned text; the dispatcher rebuilds typed lines from the batch). */
    static String payload(PayrollBatch b) {
        var sb = new StringBuilder("v1 period=").append(b.getPeriod()).append(" facility=").append(b.getFacilityId()).append('\n');
        for (var l : lines(b)) sb.append(l.account()).append('|').append(l.side()).append('|').append(l.amount()).append('\n');
        return sb.toString();
    }
}
