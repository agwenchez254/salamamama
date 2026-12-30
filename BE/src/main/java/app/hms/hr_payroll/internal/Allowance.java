package app.hms.hr_payroll.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "hr_allowance")
@Getter
@Setter
public class Allowance {
    @Id private UUID id;
    private String name;
    private BigDecimal amount;
    private boolean taxable = true;
}
