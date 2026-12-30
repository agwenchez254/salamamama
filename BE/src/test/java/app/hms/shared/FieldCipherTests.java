package app.hms.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.hms.shared.crypto.FieldCipher;
import java.util.Base64;
import org.springframework.mock.env.MockEnvironment;
import org.junit.jupiter.api.Test;

class FieldCipherTests {
    private static final String K1 = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final String K2 = Base64.getEncoder().encodeToString("blind-index-key-for-tests-only!!".getBytes());
    private final FieldCipher cipher = new FieldCipher(K1, K2);

    @Test
    void roundTripsAndNeverReusesIv() {
        String a = cipher.encrypt("12345678");
        String b = cipher.encrypt("12345678");
        assertThat(a).startsWith("v1:").doesNotContain("12345678").isNotEqualTo(b);
        assertThat(cipher.decrypt(a)).isEqualTo("12345678");
        assertThat(cipher.decrypt(b)).isEqualTo("12345678");
    }

    @Test
    void tamperedCiphertextFailsAuthentication() {
        String enc = cipher.encrypt("secret");
        char last = enc.charAt(enc.length() - 2);
        String bad = enc.substring(0, enc.length() - 2) + (last == 'A' ? 'B' : 'A') + enc.charAt(enc.length() - 1);
        assertThatThrownBy(() -> cipher.decrypt(bad)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void blindIndexIsDeterministicAndCaseInsensitive() {
        assertThat(cipher.blindIndex("a123")).isEqualTo(cipher.blindIndex(" A123 "));
        assertThat(cipher.blindIndex("a123")).isNotEqualTo(cipher.blindIndex("a124"));
    }

    @Test
    void rejectsShortKeys() {
        assertThatThrownBy(() -> new FieldCipher(Base64.getEncoder().encodeToString(new byte[16]), K2)).isInstanceOf(IllegalStateException.class);
    }

    private static final String DEV_DATA = "ZGV2LW9ubHktMzItYnl0ZS1rZXktZm9yLWhtcyEhISE=";
    private static final String DEV_INDEX = "ZGV2LW9ubHktYmxpbmQtaW5kZXgta2V5LWhtcy0hISE=";

    @Test
    void refusesMissingOrPublicDevKeysOutsideDevProfiles() {
        var prod = new MockEnvironment();
        assertThatThrownBy(() -> new FieldCipher("", K2, prod)).hasMessageContaining("required");
        assertThatThrownBy(() -> new FieldCipher(DEV_DATA, K2, prod)).hasMessageContaining("public development key");
        assertThatThrownBy(() -> new FieldCipher(K1, DEV_INDEX, prod)).hasMessageContaining("public development key");
        // a real key is fine, and the dev keys are fine under the dev profile
        new FieldCipher(K1, K2, prod);
        var dev = new MockEnvironment(); dev.setActiveProfiles("dev");
        new FieldCipher(DEV_DATA, DEV_INDEX, dev);
    }
}
