package app.hms.fiscal_etims;

import app.hms.fiscal_etims.internal.FiscalDocument;
import app.hms.fiscal_etims.internal.FiscalDocumentLine;
import app.hms.fiscal_etims.internal.FiscalDocumentRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public API of the module. {@code enqueue} is a local insert that joins the caller's transaction, so issuing an invoice
 * never calls KRA. Submission, retries and dead-lettering happen asynchronously in the worker.
 */
@Service
public class FiscalQueue {
    private final FiscalDocumentRepository docs;

    FiscalQueue(FiscalDocumentRepository docs) { this.docs = docs; }

    /** Idempotent on {@link FiscalRequest#idempotencyKey()}. */
    @Transactional
    public FiscalSummary enqueue(FiscalRequest r) {
        return summary(docs.findByIdempotencyKey(r.idempotencyKey()).orElseGet(() -> {
            var d = new FiscalDocument();
            d.setId(UUID.randomUUID());
            d.setFacilityId(r.facilityId());
            d.setReferenceType(r.referenceType());
            d.setReferenceId(r.referenceId());
            d.setDocType(r.docType());
            d.setIdempotencyKey(r.idempotencyKey());
            d.setDocumentNumber(r.documentNumber());
            d.setOriginalDocumentNumber(r.originalDocumentNumber());
            d.setIssuedAt(r.issuedAt());
            d.setCurrency(r.currency());
            d.setTaxTotal(r.taxTotal());
            d.setTotal(r.total());
            short n = 1;
            for (var l : r.lines()) {
                var fl = new FiscalDocumentLine();
                fl.setId(UUID.randomUUID());
                fl.setLineNo(n++);
                fl.setDescription(l.description());
                fl.setTariffCode(l.tariffCode());
                fl.setQuantity(l.quantity());
                fl.setUnitPrice(l.unitPrice());
                fl.setTaxClass(l.taxClass());
                fl.setTaxRate(l.taxRate());
                fl.setTaxAmount(l.taxAmount());
                fl.setLineTotal(l.lineTotal());
                d.getLines().add(fl);
            }
            return docs.save(d);
        }));
    }

    @Transactional(readOnly = true)
    public List<FiscalSummary> summariesFor(UUID referenceId) { return docs.findByReferenceId(referenceId).stream().map(FiscalQueue::summary).toList(); }

    public static FiscalSummary summary(FiscalDocument d) {
        return new FiscalSummary(d.getId(), d.getReferenceId(), d.getReferenceType(), d.getDocType(), d.getStatus(), d.getAttempts(), d.getNextAttemptAt(),
                d.getLastError(), d.getEtimsInvoiceNo(), d.getReceiptNo(), d.getControlCode(), d.getVerificationUrl(), d.getFiscalizedAt(), d.getDeadLetteredAt());
    }
}
