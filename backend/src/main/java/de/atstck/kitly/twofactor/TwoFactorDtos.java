package de.atstck.kitly.twofactor;

import jakarta.validation.constraints.NotBlank;

import java.util.List;

public final class TwoFactorDtos {
    private TwoFactorDtos() {
    }

    public record SetupResponse(String otpauthUri, String secret) {
    }

    public record CodeRequest(@NotBlank String code) {
    }

    public record DisableRequest(@NotBlank String password, @NotBlank String code) {
    }

    public record RecoveryCodesResponse(List<String> recoveryCodes) {
    }

    public record MfaLoginRequest(@NotBlank String mfaToken, @NotBlank String code) {
    }
}
