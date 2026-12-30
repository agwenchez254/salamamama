package app.hms.hr_payroll.web;

import app.hms.hr_payroll.internal.PayrollService;
import app.hms.hr_payroll.internal.RuleSet;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Statutory rule sets are platform-wide (one set drives every facility's payroll), so attesting one is a platform action,
 * not something a single facility's finance approver may do. It has no per-facility feature gate on purpose: the
 * platform super admin has no facility.
 */
@RestController
@RequestMapping("/api/v1/payroll/rule-sets")
class RuleSetAttestationController {
    record AttestRequest(@NotBlank String evidence) {}

    private final PayrollService payroll;

    RuleSetAttestationController(PayrollService payroll) { this.payroll = payroll; }

    @PostMapping("/{id}/attest")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    RuleSet attest(@PathVariable UUID id, @RequestBody @Valid AttestRequest r) { return payroll.attest(id, r.evidence()); }
}
