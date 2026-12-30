package app.hms.hr_payroll.internal;

import app.hms.hr_payroll.AccountingJournalPort;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Dev adapter: logs the journal and is idempotent in memory. Replace with the TathminiLedger / accounting adapter. */
@Component
class LoggingJournalAdapter implements AccountingJournalPort {
    private static final Logger log = LoggerFactory.getLogger(LoggingJournalAdapter.class);
    private final Set<String> posted = ConcurrentHashMap.newKeySet();

    @Override
    public boolean post(Journal j) {
        if (posted.add(j.idempotencyKey())) log.info("PAYROLL JOURNAL {} period={} lines={}", j.idempotencyKey(), j.period(), j.lines());
        return true;
    }
}
