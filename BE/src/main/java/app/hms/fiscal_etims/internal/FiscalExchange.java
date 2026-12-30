package app.hms.fiscal_etims.internal;

import app.hms.shared.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Raw request/response retained (encrypted) for KRA audit and dispute resolution. */
@Entity
@Table(name = "fiscal_exchange")
@Getter
@Setter
public class FiscalExchange {
    @Id private UUID id;
    private UUID fiscalDocumentId;
    private String direction;
    private String payloadHash;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "payload_enc") private String payload;
    private String statusCode;
    private Instant occurredAt = Instant.now();
}
