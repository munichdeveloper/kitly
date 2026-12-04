package de.atstck.kitly.security;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Prüft die JWT-Signierschlüssel beim Start. Tokens werden mit HS512 signiert, der Schlüssel braucht
 * daher mindestens 64 Byte. Leere, zu kurze und die früher fest im Repository stehenden Werte werden
 * abgelehnt, damit die Anwendung nie mit einem öffentlich bekannten Schlüssel signiert.
 */
public final class JwtSecretValidator {

    /** Mindestlänge in Byte (512 Bit für HS512). */
    public static final int MIN_LENGTH_BYTES = 64;

    /** Früher als Standard ausgelieferte, öffentlich bekannte Werte. */
    static final Set<String> KNOWN_DEFAULTS = Set.of(
            "kitly-secret-key-for-jwt-token-signing-please-change-in-production",
            "session-secret-key-for-jwt-token-signing-please-change-in-production"
    );

    private JwtSecretValidator() {
    }

    /**
     * @param variableName Name der Umgebungsvariable, die den Wert liefert (für die Fehlermeldung)
     * @param value        der Schlüssel; erscheint nie in einer Fehlermeldung
     * @throws IllegalStateException wenn der Schlüssel unbrauchbar ist
     */
    public static void validate(String variableName, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(variableName + " ist nicht gesetzt. Bitte einen zufälligen Wert mit mindestens "
                    + MIN_LENGTH_BYTES + " Byte setzen, z. B. per 'openssl rand -hex 64'.");
        }
        if (KNOWN_DEFAULTS.contains(value.trim())) {
            throw new IllegalStateException(variableName + " enthält einen öffentlich bekannten Standardwert. "
                    + "Bitte einen eigenen zufälligen Wert setzen, z. B. per 'openssl rand -hex 64'.");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length < MIN_LENGTH_BYTES) {
            throw new IllegalStateException(variableName + " ist zu kurz: mindestens " + MIN_LENGTH_BYTES
                    + " Byte nötig (HS512), z. B. per 'openssl rand -hex 64'.");
        }
    }
}
