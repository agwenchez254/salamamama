package app.hms.shared.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM field encryption (random 96-bit IV prepended) and an HMAC-SHA256 blind index
 * so encrypted identifiers stay searchable by exact match without storing plaintext.
 * Key hierarchy hook: replace the data key with a KMS-unwrapped DEK for envelope encryption.
 */
@Component
public class FieldCipher {
    private static final SecureRandom RNG = new SecureRandom();
    private static FieldCipher instance;
    private final SecretKeySpec dataKey;
    private final SecretKeySpec indexKey;

    /** Public development keys. They are accepted only when the dev, test or local profile is active. */
    static final String DEV_DATA_KEY = "ZGV2LW9ubHktMzItYnl0ZS1rZXktZm9yLWhtcyEhISE=";
    static final String DEV_INDEX_KEY = "ZGV2LW9ubHktYmxpbmQtaW5kZXgta2V5LWhtcy0hISE=";

    /** Spring uses this one: it refuses to start with a missing key, or a known public dev key outside dev/test/local. */
    @Autowired
    public FieldCipher(@Value("${hms.crypto.data-key:}") String dataKeyB64,
                       @Value("${hms.crypto.blind-index-key:}") String indexKeyB64,
                       Environment env) {
        this(checked(dataKeyB64, "hms.crypto.data-key (HMS_DATA_KEY)", DEV_DATA_KEY, env),
             checked(indexKeyB64, "hms.crypto.blind-index-key (HMS_BLIND_INDEX_KEY)", DEV_INDEX_KEY, env));
    }

    private static String checked(String value, String name, String devValue, Environment env) {
        if (value == null || value.isBlank()) throw new IllegalStateException(name + " is required: set it to base64 of 32 random bytes");
        if (devValue.equals(value) && !env.acceptsProfiles(Profiles.of("dev", "test", "local"))) {
            throw new IllegalStateException(name + " is the public development key; set a real secret key outside the dev, test and local profiles");
        }
        return value;
    }

    public FieldCipher(@Value("${hms.crypto.data-key}") String dataKeyB64,
                       @Value("${hms.crypto.blind-index-key}") String indexKeyB64) {
        byte[] k = Base64.getDecoder().decode(dataKeyB64);
        if (k.length != 32) throw new IllegalStateException("hms.crypto.data-key must decode to 32 bytes (AES-256)");
        this.dataKey = new SecretKeySpec(k, "AES");
        this.indexKey = new SecretKeySpec(Base64.getDecoder().decode(indexKeyB64), "HmacSHA256");
        instance = this; // JPA AttributeConverters are not always Spring-managed
    }

    public static FieldCipher get() {
        if (instance == null) throw new IllegalStateException("FieldCipher not initialised");
        return instance;
    }

    public String encrypt(String plain) {
        if (plain == null) return null;
        try {
            byte[] iv = new byte[12];
            RNG.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, dataKey, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return "v1:" + Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("encryption failed", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) return null;
        if (!stored.startsWith("v1:")) throw new IllegalStateException("unknown ciphertext version");
        try {
            byte[] all = Base64.getDecoder().decode(stored.substring(3));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, dataKey, new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("decryption failed", e);
        }
    }

    /** Deterministic keyed hash for exact-match lookup of an encrypted identifier. */
    public String blindIndex(String plain) {
        if (plain == null) return null;
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(indexKey);
            return Base64.getEncoder().encodeToString(m.doFinal(plain.trim().toUpperCase().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
