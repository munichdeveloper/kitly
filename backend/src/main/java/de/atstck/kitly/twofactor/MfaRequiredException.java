package de.atstck.kitly.twofactor;

/** Vom Login geworfen, wenn das Passwort stimmt, aber ein zweiter Schritt nötig ist. */
public class MfaRequiredException extends RuntimeException {
    private final String username;

    public MfaRequiredException(String username) {
        super("Zwei-Faktor-Code erforderlich");
        this.username = username;
    }

    public String getUsername() {
        return username;
    }
}
