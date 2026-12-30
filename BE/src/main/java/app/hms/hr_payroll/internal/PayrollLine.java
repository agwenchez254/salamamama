package app.hms.hr_payroll.internal;

import app.hms.shared.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "payroll_line")
@Getter
@Setter
public class PayrollLine {
    public enum BankStatus { PENDING, SETTLED, FAILED }

    @Id private UUID id;
    private String period;
    private UUID employeeId;
    private String employeeNo;
    private String fullName;
    private String payProfile;
    private BigDecimal basic;
    private BigDecimal allowances;
    private BigDecimal gross;
    private BigDecimal nssf;
    private BigDecimal shif;
    private BigDecimal ahl;
    private BigDecimal taxablePay;
    private BigDecimal taxCharged;
    private BigDecimal personalRelief;
    private BigDecimal paye;
    private BigDecimal net;
    private BigDecimal employerNssf;
    private BigDecimal employerAhl;
    private String bankCode;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "bank_account_enc") private String bankAccount;
    @Enumerated(EnumType.STRING) private BankStatus bankStatus = BankStatus.PENDING;
    private String failureReason;
    private String bankRef;
    private Instant settledAt;
    private UUID retriedInBatch;
    private boolean payslipReleased;
    private UUID releaseOverrideBy;
    private String releaseOverrideReason;
    @Version private long version;
}
