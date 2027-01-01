package de.atstck.kitly.common.exception;

/**
 * Exception thrown when a new user accepts an invitation without choosing a password.
 */
public class PasswordRequiredException extends BadRequestException {

    public PasswordRequiredException() {
        super("A password is required to create your account");
    }
}
