package app.hms.shared.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Apply with @Convert(converter = EncryptedStringConverter.class) on sensitive PHI columns. */
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {
    @Override public String convertToDatabaseColumn(String a) { return FieldCipher.get().encrypt(a); }
    @Override public String convertToEntityAttribute(String d) { return FieldCipher.get().decrypt(d); }
}
