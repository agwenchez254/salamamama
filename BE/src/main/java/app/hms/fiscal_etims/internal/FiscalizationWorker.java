package app.hms.fiscal_etims.internal;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Drains due fiscal documents. One transaction per document so a poison document or an outage cannot roll back, or block,
 * others. Multi-node safe through the row lock with SKIP LOCKED.
 */
@Component
public class FiscalizationWorker {
    private static final Logger log = LoggerFactory.getLogger(FiscalizationWorker.class);
    private static final int BATCH = 25;

    private final FiscalizationService service;

    FiscalizationWorker(FiscalizationService service) { this.service = service; }

    @Scheduled(cron = "${hms.billing.etims.retry-cron}")
    void run() { drain(Instant.now()); }

    /** Public for tests and the "retry now" action. Returns how many documents were attempted. */
    public int drain(Instant now) {
        int attempted = 0;
        for (var id : service.dueIds(now, BATCH)) {
            try {
                service.attempt(id, now);
                attempted++;
            } catch (RuntimeException e) {
                log.error("Fiscalization attempt crashed for {}", id, e);
            }
        }
        return attempted;
    }
}
