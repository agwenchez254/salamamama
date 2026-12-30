package app.hms.hr_payroll.internal;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Small HR entities grouped for readability (JPA entities must be top-level or static nested). */
public final class PayrollSupportEntities {
    private PayrollSupportEntities() {}

    @Entity @Table(name = "payroll_bank_result") @Getter @Setter
    public static class BankResult {
        @Id private UUID id;
        private UUID lineId;
        private String bankRef;
        private String status;
        private String reason;
        private Instant receivedAt = Instant.now();
    }

    @Entity @Table(name = "payroll_journal_outbox") @Getter @Setter
    public static class JournalOutbox {
        @Id private UUID id;
        private UUID batchId;
        private String idempotencyKey;
        private String payload;
        private String status = "PENDING";
        private int attempts;
        private String lastError;
        private Instant createdAt = Instant.now();
        private Instant sentAt;
    }

    @Entity @Table(name = "hr_onboarding_checklist") @Getter @Setter
    public static class Checklist {
        @Id private UUID id;
        private UUID employeeId;
        private UUID createdBy;
        private Instant createdAt = Instant.now();
        @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
        @JoinColumn(name = "checklist_id", nullable = false)
        @OrderBy("sortNo")
        private List<ChecklistItem> items = new ArrayList<>();
    }

    @Entity @Table(name = "hr_onboarding_item") @Getter @Setter
    public static class ChecklistItem {
        @Id private UUID id;
        private short sortNo;
        private String label;
        private boolean checked;
        private UUID checkedBy;
        private Instant checkedAt;
    }

    @Entity @Table(name = "hr_asset") @Getter @Setter
    public static class Asset {
        @Id private UUID id;
        private UUID facilityId;
        private String assetTag;
        private String serialNo;
        private String category;
        private String description;
        private String status = "AVAILABLE";
    }

    @Entity @Table(name = "hr_asset_assignment") @Getter @Setter
    public static class AssetAssignment {
        @Id private UUID id;
        private UUID assetId;
        private UUID employeeId;
        private Instant assignedAt = Instant.now();
        private UUID assignedBy;
        private Instant returnedAt;
        private UUID clearedBy;
        private String conditionNote;
    }
}
