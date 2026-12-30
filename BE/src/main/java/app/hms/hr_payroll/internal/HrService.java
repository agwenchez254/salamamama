package app.hms.hr_payroll.internal;

import app.hms.audit.AuditService;
import app.hms.hr_payroll.internal.PayrollSupportEntities.Asset;
import app.hms.hr_payroll.internal.PayrollSupportEntities.AssetAssignment;
import app.hms.hr_payroll.internal.PayrollSupportEntities.Checklist;
import app.hms.hr_payroll.internal.PayrollSupportEntities.ChecklistItem;
import app.hms.shared.security.CurrentUser;
import app.hms.shared.security.Role;
import app.hms.shared.web.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Employee master, onboarding checklists, serialised asset custody, offboarding clearance and P9A. */
@Service
public class HrService {
    public record AllowanceInput(String name, BigDecimal amount, boolean taxable) {}
    public record EmployeeInput(String employeeNo, String fullName, String email, String jobTitle, String department, UUID lineManagerId, UUID userId,
                                LocalDate hiredOn, Employee.PayProfile payProfile, BigDecimal basicSalary, String kraPin, String nssfNo, String shifNo,
                                String bankCode, String bankAccount, List<AllowanceInput> allowances) {}
    public record P9aMonth(String period, BigDecimal basic, BigDecimal allowances, BigDecimal gross, BigDecimal nssf, BigDecimal taxablePay,
                           BigDecimal taxCharged, BigDecimal personalRelief, BigDecimal paye) {}
    public record P9a(UUID employeeId, String employeeNo, String fullName, String kraPin, int year, List<P9aMonth> months, BigDecimal totalGross,
                      BigDecimal totalTaxablePay, BigDecimal totalPaye) {}

    private static final List<String> ONBOARDING = List.of("Signed employment contract", "ID and KRA PIN copies verified", "NSSF and SHIF registration confirmed",
            "Bank details verified", "Professional licence checked (clinical staff)", "Induction and data-protection training completed", "Assets issued and recorded");

    private final HrRepositories.Employees employees;
    private final HrRepositories.Checklists checklists;
    private final HrRepositories.Assets assets;
    private final HrRepositories.AssetAssignments assignments;
    private final HrRepositories.Lines lines;
    private final AuditService audit;

    HrService(HrRepositories.Employees employees, HrRepositories.Checklists checklists, HrRepositories.Assets assets,
              HrRepositories.AssetAssignments assignments, HrRepositories.Lines lines, AuditService audit) {
        this.employees = employees; this.checklists = checklists; this.assets = assets; this.assignments = assignments; this.lines = lines; this.audit = audit;
    }

    // ---- employees ----

    @Transactional
    public Employee create(EmployeeInput in) {
        if (employees.existsByFacilityIdAndEmployeeNo(facility(), in.employeeNo())) throw ApiException.conflict("duplicate-employee", "Employee number already exists");
        var e = new Employee();
        e.setId(UUID.randomUUID());
        e.setFacilityId(facility());
        apply(e, in);
        employees.save(e);
        var c = new Checklist();   // every new hire starts with an onboarding checklist
        c.setId(UUID.randomUUID());
        c.setEmployeeId(e.getId());
        c.setCreatedBy(CurrentUser.require().id());
        short n = 1;
        for (var label : ONBOARDING) {
            var i = new ChecklistItem();
            i.setId(UUID.randomUUID());
            i.setSortNo(n++);
            i.setLabel(label);
            c.getItems().add(i);
        }
        checklists.save(c);
        audit.event("HR_EMPLOYEE_CREATE", "Employee").resource(e.getId()).commit();
        return e;
    }

    @Transactional
    public Employee update(UUID id, EmployeeInput in) {
        var e = owned(id);
        if (!e.getEmployeeNo().equals(in.employeeNo())) throw ApiException.unprocessable("employee-no-immutable", "Employee number cannot change");
        apply(e, in);
        audit.event("HR_EMPLOYEE_UPDATE", "Employee").resource(id).commit();   // field values deliberately not logged (PII, salary)
        return e;
    }

    @Transactional(readOnly = true)
    public List<Employee> list() {
        var me = CurrentUser.require();
        var all = employees.findByFacilityIdOrderByEmployeeNo(facility());
        if (me.hasAny(Role.HR_MANAGER, Role.PAYROLL_PREPARER, Role.FINANCE_APPROVER, Role.AUDITOR, Role.ADMIN)) return all;
        var mine = employees.findByFacilityIdAndUserId(facility(), me.id()).map(Employee::getId).orElse(null);
        return all.stream().filter(e -> mine != null && mine.equals(e.getLineManagerId())).toList();   // line managers: direct reports only
    }

    @Transactional(readOnly = true)
    public Employee get(UUID id) { return owned(id); }

    // ---- onboarding ----

    @Transactional(readOnly = true)
    public List<Checklist> checklists(UUID employeeId) { ownedForTeam(employeeId); return checklists.findByEmployeeId(employeeId); }

    /** Ticking records who and when; items cannot be un-ticked (add a new item/addendum instead) so the trail stays honest. */
    @Transactional
    public Checklist tick(UUID employeeId, UUID itemId) {
        ownedForTeam(employeeId);
        var c = checklists.findByEmployeeId(employeeId).stream().filter(x -> x.getItems().stream().anyMatch(i -> i.getId().equals(itemId))).findFirst()
                .orElseThrow(() -> ApiException.notFound("Checklist item", itemId));
        var item = c.getItems().stream().filter(i -> i.getId().equals(itemId)).findFirst().orElseThrow();
        if (!item.isChecked()) {
            item.setChecked(true);
            item.setCheckedBy(CurrentUser.require().id());
            item.setCheckedAt(Instant.now());
            audit.event("HR_ONBOARDING_CHECK", "ChecklistItem").resource(itemId).reason(item.getLabel()).commit();
        }
        return c;
    }

    // ---- assets & offboarding ----

    @Transactional
    public Asset registerAsset(String tag, String serial, String category, String description) {
        if (assets.findByAssetTag(tag).isPresent()) throw ApiException.conflict("duplicate-asset", "Asset tag already registered");
        var a = new Asset();
        a.setId(UUID.randomUUID());
        a.setFacilityId(facility());
        a.setAssetTag(tag); a.setSerialNo(serial); a.setCategory(category); a.setDescription(description);
        return assets.save(a);
    }

    @Transactional(readOnly = true)
    public List<Asset> assets() { return assets.findByFacilityIdOrderByAssetTag(facility()); }

    @Transactional
    public AssetAssignment assign(UUID assetId, UUID employeeId) {
        var emp = owned(employeeId);
        if (emp.getStatus() == Employee.Status.EXITED) throw ApiException.conflict("employee-exited", "Cannot assign assets to an exited employee");
        var asset = assets.findById(assetId).filter(a -> a.getFacilityId().equals(facility())).orElseThrow(() -> ApiException.notFound("Asset", assetId));
        if (assignments.findByAssetIdAndReturnedAtIsNull(assetId).isPresent()) throw ApiException.conflict("asset-in-custody", "Asset is already assigned");
        var a = new AssetAssignment();
        a.setId(UUID.randomUUID());
        a.setAssetId(assetId);
        a.setEmployeeId(employeeId);
        a.setAssignedBy(CurrentUser.require().id());
        asset.setStatus("ASSIGNED");
        audit.event("HR_ASSET_ASSIGN", "Asset").resource(assetId).reason("employee " + emp.getEmployeeNo()).commit();
        return assignments.save(a);   // the partial unique index catches a concurrent double assignment
    }

    @Transactional
    public AssetAssignment returnAsset(UUID assetId, String conditionNote) {
        var a = assignments.findByAssetIdAndReturnedAtIsNull(assetId).orElseThrow(() -> ApiException.conflict("not-assigned", "Asset is not currently assigned"));
        owned(a.getEmployeeId());
        a.setReturnedAt(Instant.now());
        a.setClearedBy(CurrentUser.require().id());
        a.setConditionNote(conditionNote);
        assets.findById(assetId).ifPresent(x -> x.setStatus("AVAILABLE"));
        audit.event("HR_ASSET_RETURN", "Asset").resource(assetId).commit();
        return a;
    }

    @Transactional(readOnly = true)
    public List<AssetAssignment> custody(UUID employeeId) { ownedForTeam(employeeId); return assignments.findByEmployeeIdOrderByAssignedAtDesc(employeeId); }

    @Transactional
    public Employee startOffboarding(UUID id) {
        var e = owned(id);
        if (e.getStatus() != Employee.Status.ACTIVE) throw ApiException.conflict("bad-state", "Employee is not active");
        e.setStatus(Employee.Status.OFFBOARDING);
        audit.event("HR_OFFBOARD_START", "Employee").resource(id).commit();
        return e;
    }

    /** Clearance: no exit while the employee still holds company assets. */
    @Transactional
    public Employee completeExit(UUID id, LocalDate exitedOn) {
        var e = owned(id);
        if (e.getStatus() != Employee.Status.OFFBOARDING) throw ApiException.conflict("bad-state", "Start offboarding first");
        var held = assignments.findByEmployeeIdAndReturnedAtIsNull(id);
        if (!held.isEmpty()) throw ApiException.conflict("assets-outstanding", held.size() + " asset(s) not yet returned; clearance incomplete");
        e.setStatus(Employee.Status.EXITED);
        e.setExitedOn(exitedOn == null ? LocalDate.now() : exitedOn);
        audit.event("HR_OFFBOARD_COMPLETE", "Employee").resource(id).commit();
        return e;
    }

    // ---- P9A ----

    /** Annual tax deduction card from settled payroll only. TODO: PDF rendering in KRA's P9A layout (JSON now). */
    @Transactional(readOnly = true)
    public P9a p9a(UUID employeeId, int year) {
        var e = owned(employeeId);
        var me = CurrentUser.require();
        boolean self = e.getUserId() != null && e.getUserId().equals(me.id());
        if (!self && !me.hasAny(Role.HR_MANAGER, Role.PAYROLL_PREPARER, Role.FINANCE_APPROVER, Role.AUDITOR)) throw ApiException.forbidden("forbidden", "Not allowed to view this P9A");
        var months = new ArrayList<P9aMonth>();
        BigDecimal gross = BigDecimal.ZERO, taxable = BigDecimal.ZERO, paye = BigDecimal.ZERO;
        var settled = lines.findByEmployeeIdAndPeriodStartingWithAndBankStatus(employeeId, year + "-", PayrollLine.BankStatus.SETTLED);
        for (var l : settled.stream().sorted(java.util.Comparator.comparing(PayrollLine::getPeriod)).toList()) {
            months.add(new P9aMonth(l.getPeriod(), l.getBasic(), l.getAllowances(), l.getGross(), l.getNssf(), l.getTaxablePay(), l.getTaxCharged(), l.getPersonalRelief(), l.getPaye()));
            gross = gross.add(l.getGross()); taxable = taxable.add(l.getTaxablePay()); paye = paye.add(l.getPaye());
        }
        audit.event("P9A_VIEW", "Employee").resource(employeeId).reason(String.valueOf(year)).commit();
        return new P9a(e.getId(), e.getEmployeeNo(), e.getFullName(), e.getKraPin(), year, months, gross, taxable, paye);
    }

    // ---- helpers ----

    private void apply(Employee e, EmployeeInput in) {
        if (in.basicSalary() == null || in.basicSalary().signum() < 0) throw ApiException.badRequest("bad-salary", "Basic salary must be zero or more");
        e.setEmployeeNo(in.employeeNo()); e.setFullName(in.fullName()); e.setEmail(in.email()); e.setJobTitle(in.jobTitle()); e.setDepartment(in.department());
        e.setLineManagerId(in.lineManagerId()); e.setUserId(in.userId()); e.setHiredOn(in.hiredOn());
        e.setPayProfile(in.payProfile() == null ? Employee.PayProfile.WITH_ALLOWANCES : in.payProfile());
        e.setBasicSalary(in.basicSalary());
        e.setKraPin(in.kraPin()); e.setNssfNo(in.nssfNo()); e.setShifNo(in.shifNo()); e.setBankCode(in.bankCode()); e.setBankAccount(in.bankAccount());
        e.getAllowances().clear();
        if (in.allowances() != null) for (var a : in.allowances()) {
            var x = new Allowance();
            x.setId(UUID.randomUUID());
            x.setName(a.name()); x.setAmount(a.amount()); x.setTaxable(a.taxable());
            e.getAllowances().add(x);
        }
    }

    /**
     * HR managers and auditors may see any employee of the facility. A line manager only their own direct reports
     * (the same rule the employee list applies); anyone else's employee reads as not found.
     */
    private Employee ownedForTeam(UUID id) {
        var e = owned(id);
        var me = CurrentUser.require();
        if (me.hasAny(Role.HR_MANAGER, Role.AUDITOR)) return e;
        var mine = employees.findByFacilityIdAndUserId(facility(), me.id()).map(Employee::getId).orElse(null);
        if (mine == null || !mine.equals(e.getLineManagerId())) throw ApiException.notFound("Employee", id);
        return e;
    }

    private Employee owned(UUID id) {
        var e = employees.findById(id).orElseThrow(() -> ApiException.notFound("Employee", id));
        if (!e.getFacilityId().equals(facility())) throw ApiException.notFound("Employee", id);
        return e;
    }

    private UUID facility() {
        var f = CurrentUser.require().facilityId();
        if (f == null) throw ApiException.badRequest("no-facility", "User is not assigned to a facility");
        return f;
    }
}
