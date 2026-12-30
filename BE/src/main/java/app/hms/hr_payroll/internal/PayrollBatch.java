package app.hms.hr_payroll.internal;

import app.hms.shared.web.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "payroll_batch")
@Getter
@Setter
public class PayrollBatch {
    /**
     * DRAFT → LOCKED → PENDING_APPROVAL → SIGNED_APPROVED → SENT_TO_BANK_AWAITING_DISBURSEMENT → DISBURSED | PARTIALLY_DISBURSED | FAILED.
     * PENDING_APPROVAL → DRAFT (rejected); DRAFT/LOCKED/PENDING_APPROVAL → CANCELLED. Failed lines are retried in a NEW batch (re-approved).
     */
    public enum Status {
        DRAFT, LOCKED, PENDING_APPROVAL, SIGNED_APPROVED, SENT_TO_BANK_AWAITING_DISBURSEMENT, PARTIALLY_DISBURSED, DISBURSED, FAILED, CANCELLED;

        public boolean canMoveTo(Status n) {
            return switch (this) {
                case DRAFT -> n == LOCKED || n == CANCELLED;
                case LOCKED -> n == PENDING_APPROVAL || n == DRAFT || n == CANCELLED;
                case PENDING_APPROVAL -> n == SIGNED_APPROVED || n == DRAFT || n == CANCELLED;
                case SIGNED_APPROVED -> n == SENT_TO_BANK_AWAITING_DISBURSEMENT;
                case SENT_TO_BANK_AWAITING_DISBURSEMENT -> n == DISBURSED || n == PARTIALLY_DISBURSED || n == FAILED;
                case PARTIALLY_DISBURSED, FAILED -> n == DISBURSED || n == PARTIALLY_DISBURSED || n == FAILED;   // late bank results
                case DISBURSED, CANCELLED -> false;
            };
        }
    }

    @Id private UUID id;
    private UUID facilityId;
    private String period;
    private UUID ruleSetId;
    @Enumerated(EnumType.STRING) private Status status = Status.DRAFT;
    private UUID parentBatchId;
    private String idempotencyKey;
    private UUID preparedBy;
    private Instant lockedAt;
    private String bankFile;
    @Column(name = "bank_file_sha256") private String bankFileSha256;
    private Instant submittedAt;
    private UUID approvedBy;
    private Instant approvedAt;
    private String rejectedReason;
    private Instant sentAt;
    private BigDecimal totalGross = BigDecimal.ZERO;
    private BigDecimal totalNet = BigDecimal.ZERO;
    private Instant createdAt = Instant.now();
    @Version private long version;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "batch_id", nullable = false)
    @OrderBy("employeeNo")
    private List<PayrollLine> lines = new ArrayList<>();

    public void moveTo(Status next) {
        if (!status.canMoveTo(next)) throw ApiException.conflict("bad-state", "Batch cannot move from " + status + " to " + next);
        status = next;
    }

    public boolean isRetry() { return parentBatchId != null; }
}
