package app.hms.hr_payroll.internal;

import app.hms.hr_payroll.internal.PayrollSupportEntities.Asset;
import app.hms.hr_payroll.internal.PayrollSupportEntities.AssetAssignment;
import app.hms.hr_payroll.internal.PayrollSupportEntities.BankResult;
import app.hms.hr_payroll.internal.PayrollSupportEntities.Checklist;
import app.hms.hr_payroll.internal.PayrollSupportEntities.JournalOutbox;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public final class HrRepositories {
    private HrRepositories() {}

    public interface Employees extends JpaRepository<Employee, UUID> {
        List<Employee> findByFacilityIdOrderByEmployeeNo(UUID facilityId);
        List<Employee> findByFacilityIdAndStatus(UUID facilityId, Employee.Status status);
        Optional<Employee> findByFacilityIdAndUserId(UUID facilityId, UUID userId);
        boolean existsByFacilityIdAndEmployeeNo(UUID facilityId, String employeeNo);
    }

    public interface RuleSets extends JpaRepository<RuleSet, UUID> {
        @Query("select r from RuleSet r where r.verified = true and r.effectiveFrom <= :on order by r.effectiveFrom desc limit 1")
        Optional<RuleSet> latestVerified(@Param("on") LocalDate on);
    }

    public interface Batches extends JpaRepository<PayrollBatch, UUID> {
        Optional<PayrollBatch> findByIdempotencyKey(String key);
        List<PayrollBatch> findByFacilityIdOrderByCreatedAtDesc(UUID facilityId);
    }

    public interface Lines extends JpaRepository<PayrollLine, UUID> {
        List<PayrollLine> findByEmployeeIdOrderByPeriodDesc(UUID employeeId);
        List<PayrollLine> findByEmployeeIdAndPeriodStartingWithAndBankStatus(UUID employeeId, String yearPrefix, PayrollLine.BankStatus status);
        boolean existsByEmployeeIdAndPeriodAndBankStatus(UUID employeeId, String period, PayrollLine.BankStatus status);
    }

    public interface BankResults extends JpaRepository<BankResult, UUID> {
        boolean existsByLineIdAndBankRef(UUID lineId, String bankRef);
    }

    public interface Journals extends JpaRepository<JournalOutbox, UUID> {
        List<JournalOutbox> findTop50ByStatusOrderByCreatedAt(String status);
    }

    public interface Checklists extends JpaRepository<Checklist, UUID> {
        List<Checklist> findByEmployeeId(UUID employeeId);
    }

    public interface Assets extends JpaRepository<Asset, UUID> {
        Optional<Asset> findByAssetTag(String tag);
        List<Asset> findByFacilityIdOrderByAssetTag(UUID facilityId);
    }

    public interface AssetAssignments extends JpaRepository<AssetAssignment, UUID> {
        List<AssetAssignment> findByEmployeeIdAndReturnedAtIsNull(UUID employeeId);
        Optional<AssetAssignment> findByAssetIdAndReturnedAtIsNull(UUID assetId);
        List<AssetAssignment> findByEmployeeIdOrderByAssignedAtDesc(UUID employeeId);
    }
}
