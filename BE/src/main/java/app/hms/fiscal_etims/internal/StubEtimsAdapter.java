package app.hms.fiscal_etims.internal;

import app.hms.fiscal_etims.FiscalizationPort;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Local/dev adapter standing in for eTIMS. Deterministic and idempotent: a repeated key returns the same identifiers.
 * {@link #setOutage(boolean)} simulates a KRA outage; a line description containing "REJECT" simulates a rejection.
 * Identifiers are fake and carry no fiscal validity. Real OSCU/VSCU adapters: TODO (spec unverified, see {@link FiscalizationPort}).
 */
@Component
@ConditionalOnProperty(name = "hms.billing.etims.mode", havingValue = "STUB", matchIfMissing = true)
public class StubEtimsAdapter implements FiscalizationPort {
    private final AtomicBoolean outage = new AtomicBoolean(false);
    private final AtomicLong seq = new AtomicLong(1000);
    private final Map<String, Result.Success> issued = new ConcurrentHashMap<>();

    public void setOutage(boolean down) { outage.set(down); }

    @Override
    public Result submit(Submission s) {
        if (outage.get()) return new Result.Retryable("eTIMS unreachable (simulated outage)", "{\"error\":\"503\"}");
        var prior = issued.get(s.idempotencyKey());
        if (prior != null) return prior;
        if (s.lines().stream().anyMatch(l -> l.description().toUpperCase().contains("REJECT"))) {
            return new Result.Rejected("Simulated KRA validation rejection", "{\"error\":\"422\"}");
        }
        long n = seq.incrementAndGet();
        var ok = new Result.Success("STUB-SCU-" + n, "RCPT-" + n, "CTRL" + Long.toHexString(n * 7919L).toUpperCase(),
                "https://etims.invalid/verify/" + n, Instant.now(), "{\"resultCd\":\"000\",\"stub\":true}");
        issued.put(s.idempotencyKey(), ok);
        return ok;
    }
}
