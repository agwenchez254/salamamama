package app.hms.billing.internal;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public final class Repositories {
    private Repositories() {}

    public interface Invoices extends JpaRepository<Invoice, UUID> {
        Optional<Invoice> findByIdempotencyKey(String key);
        List<Invoice> findByPatientIdOrderByCreatedAtDesc(UUID patientId);
        @Query(value = "select 'INV-' || to_char(now(), 'YYYY') || '-' || nextval('invoice_no_seq')", nativeQuery = true)
        String nextNumber();
    }

    public interface Adjustments extends JpaRepository<Adjustment, UUID> {
        Optional<Adjustment> findByIdempotencyKey(String key);
        List<Adjustment> findByInvoiceIdOrderByCreatedAt(UUID invoiceId);
        @Query("select coalesce(sum(a.amount), 0) from Adjustment a where a.invoiceId = :invoiceId")
        BigDecimal totalFor(@Param("invoiceId") UUID invoiceId);
    }

    public interface Claims extends JpaRepository<Claim, UUID> {
        Optional<Claim> findByIdempotencyKey(String key);
        List<Claim> findByInvoiceId(UUID invoiceId);
    }
}
