package de.atstck.kitly.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtSecretValidatorTest {

    private static final String VALID = "a".repeat(JwtSecretValidator.MIN_LENGTH_BYTES);

    @Test
    void acceptsRandomSecretWithEnoughBytes() {
        assertThatCode(() -> JwtSecretValidator.validate("JWT_SECRET", VALID)).doesNotThrowAnyException();
    }

    @Test
    void rejectsMissingSecret() {
        assertThatThrownBy(() -> JwtSecretValidator.validate("JWT_SECRET", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
        assertThatThrownBy(() -> JwtSecretValidator.validate("JWT_SECRET", "  "))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsTooShortSecretWithoutLeakingIt() {
        String shortSecret = "b".repeat(JwtSecretValidator.MIN_LENGTH_BYTES - 1);
        assertThatThrownBy(() -> JwtSecretValidator.validate("JWT_SESSION_SECRET", shortSecret))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SESSION_SECRET")
                .hasMessageNotContaining(shortSecret);
    }

    @Test
    void rejectsFormerDefaults() {
        for (String known : JwtSecretValidator.KNOWN_DEFAULTS) {
            assertThatThrownBy(() -> JwtSecretValidator.validate("JWT_SECRET", known))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Standardwert")
                    .hasMessageNotContaining(known);
        }
    }
}
