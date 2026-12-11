package de.atstck.kitly.twofactor;

public class InvalidMfaTokenException extends RuntimeException {
    public InvalidMfaTokenException() {
        super("Ungültiger oder abgelaufener MFA-Token");
    }
}
