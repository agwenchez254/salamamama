package app.hms.hr_payroll.internal;

import app.hms.shared.crypto.EncryptedStringConverter;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "hr_employee")
@Getter
@Setter
public class Employee {
    public enum Status { ACTIVE, OFFBOARDING, EXITED }
    public enum PayProfile { WITH_ALLOWANCES, WITHOUT_ALLOWANCES }

    @Id private UUID id;
    private UUID facilityId;
    private UUID userId;
    private String employeeNo;
    private String fullName;
    private String email;
    private String jobTitle;
    private String department;
    private UUID lineManagerId;
    @Enumerated(EnumType.STRING) private Status status = Status.ACTIVE;
    private LocalDate hiredOn;
    private LocalDate exitedOn;
    @Enumerated(EnumType.STRING) private PayProfile payProfile = PayProfile.WITH_ALLOWANCES;
    private BigDecimal basicSalary;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "kra_pin_enc") private String kraPin;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "nssf_no_enc") private String nssfNo;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "shif_no_enc") private String shifNo;
    private String bankCode;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "bank_account_enc") private String bankAccount;
    @Version private long version;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "employee_id", nullable = false)
    private List<Allowance> allowances = new ArrayList<>();
}
