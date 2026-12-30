package app.hms.hr_payroll.internal;

import app.hms.hr_payroll.AccountingJournalPort;
import app.hms.hr_payroll.AccountingJournalPort.Side;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Outbox dispatcher: delivers payroll summary journals to accounting; idempotent keys make redelivery safe. */
@Component
class JournalDispatcher {
    private static final Logger log = LoggerFactory.getLogger(JournalDispatcher.class);
    private final HrRepositories.Journals journals;
    private final AccountingJournalPort port;

    JournalDispatcher(HrRepositories.Journals journals, AccountingJournalPort port) { this.journals = journals; this.port = port; }

    @Scheduled(fixedDelayString = "${hms.payroll.journal-interval-ms:60000}")
    @Transactional
    void dispatch() {
        for (var o : journals.findTop50ByStatusOrderByCreatedAt("PENDING")) {
            try {
                var j = parse(o.getIdempotencyKey(), o.getPayload());
                if (port.post(j)) { o.setStatus("SENT"); o.setSentAt(Instant.now()); }
                o.setAttempts(o.getAttempts() + 1);
            } catch (RuntimeException e) {
                o.setAttempts(o.getAttempts() + 1);
                o.setLastError(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                log.warn("Journal {} delivery failed: {}", o.getIdempotencyKey(), e.getMessage());
            }
        }
    }

    static AccountingJournalPort.Journal parse(String key, String payload) {
        var rows = payload.split("\n");
        String[] head = rows[0].split(" ");
        String period = head[1].substring("period=".length()), facility = head[2].substring("facility=".length());
        var lines = new ArrayList<AccountingJournalPort.Line>();
        for (int i = 1; i < rows.length; i++) {
            String[] p = rows[i].split("\\|");
            lines.add(new AccountingJournalPort.Line(p[0], Side.valueOf(p[1]), new BigDecimal(p[2]), null));
        }
        return new AccountingJournalPort.Journal(key, facility, period, "KES", lines);
    }
}
