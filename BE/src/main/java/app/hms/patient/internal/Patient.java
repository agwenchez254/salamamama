package app.hms.patient.internal;

import app.hms.shared.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "patient")
@Getter
@Setter
public class Patient {
    @Id private UUID id;
    private String mrn;
    private String givenName;
    private String familyName;
    private LocalDate birthDate;
    private String sex;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "phone_enc") private String phone;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "national_id_enc") private String nationalId;
    private String nationalIdHash;
    @Convert(converter = EncryptedStringConverter.class) @Column(name = "address_enc") private String address;
    private UUID facilityId;
    private UUID motherPatientId;
    private boolean deceased;
    private UUID createdBy;
    private Instant createdAt = Instant.now();
    private Instant updatedAt = Instant.now();
    @Version private long version;
}
