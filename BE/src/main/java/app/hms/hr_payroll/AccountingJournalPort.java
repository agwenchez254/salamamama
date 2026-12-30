package app.hms.hr_payroll;

import java.math.BigDecimal;
import java.util.List;

/**
 * Outbound port to external accounting (e.g. TathminiLedger). Implementations must be idempotent on {@link Journal#idempotencyKey()}.
 * The journal is a summary (wages, employer costs, statutory clearing, net pay clearing) — never per-employee data.
 */
public interface AccountingJournalPort {
    enum Side { DEBIT, CREDIT }
    record Line(String account, Side side, BigDecimal amount, String memo) {}
    record Journal(String idempotencyKey, String facilityId, String period, String currency, List<Line> lines) {}

    /** @return true when the accounting system accepted (or had already accepted) the journal. */
    boolean post(Journal journal);
}
