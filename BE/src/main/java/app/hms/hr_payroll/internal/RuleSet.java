package app.hms.hr_payroll.internal;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "hr_statutory_rule_set")
@Getter
@Setter
public class RuleSet {
    @Embeddable
    public record PayeBand(short bandNo, BigDecimal upperLimit, BigDecimal rate) {}

    @Id private UUID id;
    private String code;
    private LocalDate effectiveFrom;
    private BigDecimal personalRelief;
    private BigDecimal nssfRate;
    private BigDecimal nssfLel;
    private BigDecimal nssfUel;
    private BigDecimal shifRate;
    private BigDecimal shifMin;
    private BigDecimal ahlRate;
    private boolean nssfDeductible;
    private boolean shifDeductible;
    private boolean ahlDeductible;
    private boolean verified;
    private UUID verifiedBy;
    private Instant verifiedAt;
    private String notes;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "hr_paye_band", joinColumns = @JoinColumn(name = "rule_set_id"))
    @OrderBy("bandNo")
    private List<PayeBand> bands = new ArrayList<>();
}
