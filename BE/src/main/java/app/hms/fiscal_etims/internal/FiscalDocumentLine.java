package app.hms.fiscal_etims.internal;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "fiscal_document_line")
@Getter
@Setter
public class FiscalDocumentLine {
    @Id private UUID id;
    private short lineNo;
    private String description;
    private String tariffCode;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private String taxClass;
    private BigDecimal taxRate;
    private BigDecimal taxAmount;
    private BigDecimal lineTotal;
}
