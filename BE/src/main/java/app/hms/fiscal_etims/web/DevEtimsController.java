package app.hms.fiscal_etims.web;

import app.hms.fiscal_etims.internal.StubEtimsAdapter;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** DEV PROFILE ONLY: simulates a KRA outage on the stub adapter so the retry/reconciliation flow can be exercised by hand. */
@RestController
@Profile("dev")
@RequestMapping("/api/v1/dev/etims")
@PreAuthorize("hasRole('ADMIN')")
class DevEtimsController {
    private final StubEtimsAdapter stub;

    DevEtimsController(StubEtimsAdapter stub) { this.stub = stub; }

    @PostMapping("/outage")
    Map<String, Boolean> outage(@RequestParam boolean down) {
        stub.setOutage(down);
        return Map.of("outage", down);
    }
}
