package app.hms.hr_payroll.web;

import app.hms.entitlements.Feature;
import app.hms.entitlements.RequiresFeature;
import app.hms.hr_payroll.internal.Employee;
import app.hms.hr_payroll.internal.HrService;
import app.hms.hr_payroll.internal.PayrollSupportEntities.Asset;
import app.hms.hr_payroll.internal.PayrollSupportEntities.AssetAssignment;
import app.hms.hr_payroll.internal.PayrollSupportEntities.Checklist;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** HRMS add-on: employees, onboarding, assets, offboarding, P9A. 403 when the facility has no HRMS_PAYROLL_ADDON subscription. */
@RestController
@RequiresFeature(Feature.HRMS_PAYROLL_ADDON)
@RequestMapping("/api/v1/hr")
class HrController {
    /** Sensitive identifiers are masked; bank account and PINs are never returned in lists. */
    record EmployeeView(UUID id, String employeeNo, String fullName, String email, String jobTitle, String department, UUID lineManagerId,
                        Employee.Status status, LocalDate hiredOn, LocalDate exitedOn, Employee.PayProfile payProfile, BigDecimal basicSalary,
                        String kraPinMasked, String bankCode, boolean hasBankAccount) {
        static EmployeeView of(Employee e, boolean showSalary) {
            return new EmployeeView(e.getId(), e.getEmployeeNo(), e.getFullName(), e.getEmail(), e.getJobTitle(), e.getDepartment(), e.getLineManagerId(),
                    e.getStatus(), e.getHiredOn(), e.getExitedOn(), e.getPayProfile(), showSalary ? e.getBasicSalary() : null, mask(e.getKraPin()), e.getBankCode(),
                    e.getBankAccount() != null && !e.getBankAccount().isBlank());
        }
        private static String mask(String s) { return s == null || s.length() < 4 ? null : "*".repeat(s.length() - 3) + s.substring(s.length() - 3); }
    }
    record AssetRequest(@NotBlank String assetTag, String serialNo, @NotBlank String category, @NotBlank String description) {}
    record AssignRequest(@NotNull UUID employeeId) {}
    record ReturnRequest(String conditionNote) {}
    record ExitRequest(LocalDate exitedOn) {}

    private final HrService hr;

    HrController(HrService hr) { this.hr = hr; }

    @GetMapping("/employees")
    @PreAuthorize("hasAnyRole('HR_MANAGER','LINE_MANAGER','PAYROLL_PREPARER','FINANCE_APPROVER','AUDITOR')")
    List<EmployeeView> employees() {
        boolean salary = app.hms.shared.security.CurrentUser.require().hasAny(app.hms.shared.security.Role.HR_MANAGER, app.hms.shared.security.Role.PAYROLL_PREPARER,
                app.hms.shared.security.Role.FINANCE_APPROVER, app.hms.shared.security.Role.AUDITOR);
        return hr.list().stream().map(e -> EmployeeView.of(e, salary)).toList();
    }

    @PostMapping("/employees")
    @PreAuthorize("hasRole('HR_MANAGER')")
    EmployeeView create(@RequestBody @jakarta.validation.Valid EmployeeBody b) { return EmployeeView.of(hr.create(b.toInput()), true); }

    @PutMapping("/employees/{id}")
    @PreAuthorize("hasRole('HR_MANAGER')")
    EmployeeView update(@PathVariable UUID id, @RequestBody @jakarta.validation.Valid EmployeeBody b) { return EmployeeView.of(hr.update(id, b.toInput()), true); }

    @GetMapping("/employees/{id}/onboarding")
    @PreAuthorize("hasAnyRole('HR_MANAGER','LINE_MANAGER','AUDITOR')")
    List<Checklist> onboarding(@PathVariable UUID id) { return hr.checklists(id); }

    @PostMapping("/employees/{id}/onboarding/{itemId}/check")
    @PreAuthorize("hasAnyRole('HR_MANAGER','LINE_MANAGER')")
    Checklist check(@PathVariable UUID id, @PathVariable UUID itemId) { return hr.tick(id, itemId); }

    @PostMapping("/employees/{id}/offboarding/start")
    @PreAuthorize("hasRole('HR_MANAGER')")
    EmployeeView startOffboarding(@PathVariable UUID id) { return EmployeeView.of(hr.startOffboarding(id), true); }

    @PostMapping("/employees/{id}/offboarding/complete")
    @PreAuthorize("hasRole('HR_MANAGER')")
    EmployeeView complete(@PathVariable UUID id, @RequestBody(required = false) ExitRequest r) {
        return EmployeeView.of(hr.completeExit(id, r == null ? null : r.exitedOn()), true);
    }

    @GetMapping("/employees/{id}/custody")
    @PreAuthorize("hasAnyRole('HR_MANAGER','LINE_MANAGER','AUDITOR')")
    List<AssetAssignment> custody(@PathVariable UUID id) { return hr.custody(id); }

    @GetMapping("/employees/{id}/p9a")
    @PreAuthorize("hasAnyRole('HR_MANAGER','PAYROLL_PREPARER','FINANCE_APPROVER','AUDITOR','EMPLOYEE')")
    HrService.P9a p9a(@PathVariable UUID id, @RequestParam int year) { return hr.p9a(id, year); }

    @GetMapping("/assets")
    @PreAuthorize("hasAnyRole('HR_MANAGER','AUDITOR')")
    List<Asset> assets() { return hr.assets(); }

    @PostMapping("/assets")
    @PreAuthorize("hasRole('HR_MANAGER')")
    Asset register(@RequestBody @jakarta.validation.Valid AssetRequest r) { return hr.registerAsset(r.assetTag(), r.serialNo(), r.category(), r.description()); }

    @PostMapping("/assets/{id}/assign")
    @PreAuthorize("hasRole('HR_MANAGER')")
    AssetAssignment assign(@PathVariable UUID id, @RequestBody @jakarta.validation.Valid AssignRequest r) { return hr.assign(id, r.employeeId()); }

    @PostMapping("/assets/{id}/return")
    @PreAuthorize("hasRole('HR_MANAGER')")
    AssetAssignment returned(@PathVariable UUID id, @RequestBody(required = false) ReturnRequest r) { return hr.returnAsset(id, r == null ? null : r.conditionNote()); }
}
