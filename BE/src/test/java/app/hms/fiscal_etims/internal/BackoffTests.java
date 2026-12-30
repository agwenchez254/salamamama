package app.hms.fiscal_etims.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class BackoffTests {
    @Test
    void doublesFromThirtySecondsAndCapsAtOneHour() {
        assertThat(FiscalizationService.backoff(1)).isEqualTo(Duration.ofSeconds(30));
        assertThat(FiscalizationService.backoff(2)).isEqualTo(Duration.ofSeconds(60));
        assertThat(FiscalizationService.backoff(3)).isEqualTo(Duration.ofSeconds(120));
        assertThat(FiscalizationService.backoff(50)).isEqualTo(Duration.ofHours(1));
    }
}
