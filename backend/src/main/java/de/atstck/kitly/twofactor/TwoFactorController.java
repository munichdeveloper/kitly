package de.atstck.kitly.twofactor;

import de.atstck.kitly.twofactor.TwoFactorDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

@RestController
public class TwoFactorController {

    private final TwoFactorService service;

    public TwoFactorController(TwoFactorService service) {
        this.service = service;
    }

    @PostMapping("/api/auth/2fa/setup")
    public ResponseEntity<?> setup(Authentication auth) {
        return handle(() -> ResponseEntity.ok(service.setup(auth.getName())));
    }

    @PostMapping("/api/auth/2fa/enable")
    public ResponseEntity<?> enable(@Valid @RequestBody CodeRequest req, Authentication auth) {
        return handle(() -> ResponseEntity.ok(new RecoveryCodesResponse(service.enable(auth.getName(), req.code()))));
    }

    @PostMapping("/api/auth/2fa/disable")
    public ResponseEntity<?> disable(@Valid @RequestBody DisableRequest req, Authentication auth) {
        return handle(() -> {
            service.disable(auth.getName(), req.password(), req.code());
            return ResponseEntity.ok(Map.of("message", "Zwei-Faktor-Anmeldung deaktiviert"));
        });
    }

    @PostMapping("/api/auth/2fa/recovery-codes")
    public ResponseEntity<?> recoveryCodes(@Valid @RequestBody CodeRequest req, Authentication auth) {
        return handle(() -> ResponseEntity.ok(
                new RecoveryCodesResponse(service.regenerateRecoveryCodes(auth.getName(), req.code()))));
    }

    @PostMapping("/api/auth/login/2fa")
    public ResponseEntity<?> loginSecondStep(@Valid @RequestBody MfaLoginRequest req) {
        return handle(() -> ResponseEntity.ok(service.completeLogin(req.mfaToken(), req.code())));
    }

    @PostMapping("/api/platform/users/{id}/2fa/reset")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ResponseEntity<?> adminReset(@PathVariable UUID id) {
        return handle(() -> {
            service.adminReset(id);
            return ResponseEntity.ok(Map.of("message", "Zwei-Faktor-Anmeldung zurückgesetzt"));
        });
    }

    private ResponseEntity<?> handle(Supplier<ResponseEntity<?>> action) {
        try {
            return action.get();
        } catch (TooManyTwoFactorAttemptsException e) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()))
                    .body(Map.of("message", e.getMessage()));
        } catch (InvalidMfaTokenException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", e.getMessage()));
        } catch (InvalidTwoFactorCodeException | IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}
