package app.hms.billing.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Dev adapter: acknowledges every claim locally. Replace with a real payer adapter per payer. */
@Component
class LoggingClaimGateway implements ClaimGateway {
    private static final Logger log = LoggerFactory.getLogger(LoggingClaimGateway.class);

    @Override
    public Receipt submit(Submission s) {
        log.info("CLAIM submitted payer={} invoice={} total={} key={}", s.payer(), s.invoiceNumber(), s.total(), s.idempotencyKey());
        return new Receipt(true, "STUB-" + Math.abs(s.idempotencyKey().hashCode()), "queued");
    }
}
