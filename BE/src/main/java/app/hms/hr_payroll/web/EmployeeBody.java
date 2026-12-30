package app.hms.hr_payroll.web;

import app.hms.hr_payroll.internal.Employee;
import app.hms.hr_payroll.internal.HrService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

record EmployeeBody(@NotBlank String employeeNo, @NotBlank String fullName, @Email String email, String jobTitle, String department, UUID lineManagerId,
                    UUID userId, @NotNull LocalDate hiredOn, Employee.PayProfile payProfile, @NotNull @DecimalMin("0.00") BigDecimal basicSalary,
                    String kraPin, String nssfNo, String shifNo,
                    @Pattern(regexp = "[A-Z0-9]{2,10}", message = "Bank code must be 2 to 10 capital letters or digits") String bankCode,
                    @Pattern(regexp = "[A-Za-z0-9]{5,34}", message = "Account must be 5 to 34 letters or digits, with no spaces or symbols") String bankAccount, @Valid List<AllowanceBody> allowances) {
    record AllowanceBody(@NotBlank String name, @NotNull @DecimalMin("0.00") BigDecimal amount, boolean taxable) {}

    HrService.EmployeeInput toInput() {
        return new HrService.EmployeeInput(employeeNo, fullName, email, jobTitle, department, lineManagerId, userId, hiredOn, payProfile, basicSalary, kraPin, nssfNo,
                shifNo, bankCode, bankAccount, allowances == null ? List.of() : allowances.stream().map(a -> new HrService.AllowanceInput(a.name(), a.amount(), a.taxable())).toList());
    }
}
