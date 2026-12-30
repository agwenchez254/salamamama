package app.hms.fiscal_etims.internal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FiscalExchangeRepository extends JpaRepository<FiscalExchange, UUID> {
    List<FiscalExchange> findByFiscalDocumentIdOrderByOccurredAt(UUID fiscalDocumentId);
}
