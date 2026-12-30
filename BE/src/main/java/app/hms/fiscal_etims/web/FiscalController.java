package app.hms.fiscal_etims.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.fiscal_etims.FiscalQueue;
import app.hms.fiscal_etims.FiscalStatus;
import app.hms.fiscal_etims.FiscalSummary;
import app.hms.fiscal_etims.internal.FiscalizationService;
import app.hms.fiscal_etims.internal.FiscalizationWorker;
import app.hms.shared.web.ApiException;
import app.hms.shared.web.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Fiscalization queue and reconciliation console API. Documents carry no patient identity. */
@RestController
@RequiresFeature(Feature.ETIMS_SHA_CONNECTOR)
@RequestMapping("/api/v1/fiscal")
@PreAuthorize("hasAnyRole('BILLING','ADMIN')")
class FiscalController {
    record ReconcileRequest(@NotNull Action action, String etimsInvoiceNo, String receiptNo, String controlCode,
                            @NotBlank @Size(min = 5, max = 500) String reason) {
        enum Action { REQUEUE, MARK_FISCALIZED }
    }

    private static final Map<String, String> SORTS = Map.of("createdAt", "createdAt", "status", "status", "attempts", "attempts", "nextAttemptAt", "nextAttemptAt");

    private final FiscalizationService service;
    private final FiscalizationWorker worker;

    FiscalController(FiscalizationService service, FiscalizationWorker worker) { this.service = service; this.worker = worker; }

    @GetMapping("/documents")
    PageResponse<FiscalSummary> queue(@RequestParam(required = false) Set<FiscalStatus> status, @RequestParam(defaultValue = "createdAt,desc") String sort,
                                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        String[] parts = sort.split(",");
        String prop = SORTS.get(parts[0]);
        if (prop == null) throw ApiException.badRequest("bad-sort", "Unsupported sort key; use one of " + SORTS.keySet());
        var dir = parts.length > 1 && parts[1].equalsIgnoreCase("asc") ? Sort.Direction.ASC : Sort.Direction.DESC;
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(dir, prop));
        return PageResponse.of(service.list(status, pageable), FiscalQueue::summary);
    }

    @PostMapping("/documents/{id}/reconcile")
    FiscalSummary reconcile(@PathVariable UUID id, @Valid @RequestBody ReconcileRequest r) {
        return FiscalQueue.summary(switch (r.action()) {
            case REQUEUE -> service.requeue(id, r.reason());
            case MARK_FISCALIZED -> service.markFiscalizedManually(id, r.etimsInvoiceNo(), r.receiptNo(), r.controlCode(), r.reason());
        });
    }

    /** "Retry now" (the scheduler normally does this). */
    @PostMapping("/documents/drain")
    Map<String, Integer> drain() { return Map.of("attempted", worker.drain(Instant.now())); }
}
