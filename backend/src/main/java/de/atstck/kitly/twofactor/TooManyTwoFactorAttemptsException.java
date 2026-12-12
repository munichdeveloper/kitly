package de.atstck.kitly.twofactor;

public class TooManyTwoFactorAttemptsException extends RuntimeException {
    private final long retryAfterSeconds;

    public TooManyTwoFactorAttemptsException(long retryAfterSeconds) {
        super("Zu viele Fehlversuche. Bitte später erneut versuchen.");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
