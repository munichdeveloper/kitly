package de.atstck.kitly.twofactor;

import de.atstck.kitly.dto.AuthResponse;
import de.atstck.kitly.entity.User;
import de.atstck.kitly.repository.UserRepository;
import de.atstck.kitly.security.CustomUserDetailsService;
import de.atstck.kitly.security.JwtUtil;
import de.atstck.kitly.twofactor.TwoFactorDtos.SetupResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class TwoFactorService {

    static final int RECOVERY_CODE_COUNT = 10;
    private static final String RECOVERY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

    private final UserRepository userRepository;
    private final UserRecoveryCodeRepository recoveryCodeRepository;
    private final TotpSecretCipher cipher;
    private final MfaTokenService mfaTokenService;
    private final TwoFactorRateLimiter rateLimiter;
    private final PasswordEncoder passwordEncoder;
    private final CustomUserDetailsService userDetailsService;
    private final JwtUtil jwtUtil;
    private final String issuer;
    private final SecureRandom random = new SecureRandom();
    private Clock clock = Clock.systemUTC();

    public TwoFactorService(UserRepository userRepository, UserRecoveryCodeRepository recoveryCodeRepository,
                            TotpSecretCipher cipher, MfaTokenService mfaTokenService,
                            TwoFactorRateLimiter rateLimiter, PasswordEncoder passwordEncoder,
                            CustomUserDetailsService userDetailsService, JwtUtil jwtUtil,
                            @Value("${kitly.totp.issuer:Kitly}") String issuer) {
        this.userRepository = userRepository;
        this.recoveryCodeRepository = recoveryCodeRepository;
        this.cipher = cipher;
        this.mfaTokenService = mfaTokenService;
        this.rateLimiter = rateLimiter;
        this.passwordEncoder = passwordEncoder;
        this.userDetailsService = userDetailsService;
        this.jwtUtil = jwtUtil;
        this.issuer = issuer;
    }

    void setClock(Clock clock) {
        this.clock = clock;
    }

    public String issueMfaToken(String username) {
        return mfaTokenService.issue(username);
    }

    @Transactional
    public SetupResponse setup(String username) {
        User user = load(username);
        if (isEnabled(user)) {
            throw new IllegalStateException("Zwei-Faktor-Anmeldung ist bereits aktiv");
        }
        String secret = Totp.generateSecret();
        user.setTotpSecret(cipher.encrypt(secret));
        user.setTotpLastUsedStep(null);
        userRepository.save(user);
        String label = enc(issuer) + ":" + enc(user.getEmail());
        String uri = "otpauth://totp/" + label + "?secret=" + secret + "&issuer=" + enc(issuer)
                + "&algorithm=SHA1&digits=" + Totp.DIGITS + "&period=" + Totp.STEP_SECONDS;
        return new SetupResponse(uri, secret);
    }

    @Transactional
    public List<String> enable(String username, String code) {
        User user = load(username);
        if (isEnabled(user)) {
            throw new IllegalStateException("Zwei-Faktor-Anmeldung ist bereits aktiv");
        }
        if (user.getTotpSecret() == null) {
            throw new IllegalStateException("Zuerst die Einrichtung starten");
        }
        rateLimiter.check(user.getId());
        if (!consumeTotp(user, code)) {
            rateLimiter.recordFailure(user.getId());
            throw new InvalidTwoFactorCodeException("Ungültiger Code");
        }
        rateLimiter.reset(user.getId());
        user.setTotpEnabled(true);
        user.setTotpEnabledAt(LocalDateTime.now());
        userRepository.save(user);
        // Hinweis: Bereits ausgestellte JWTs lassen sich hier nicht widerrufen. SessionService und JwtUtil führen
        // weder eine Token-Version noch eine Sperrliste je Nutzer; Tokens laufen nach ihrer Gültigkeit ab
        // (Session 15 min, Login-Token 24 h). Ein serverseitiger Widerruf bräuchte eine solche Erweiterung.
        return replaceRecoveryCodes(user);
    }

    @Transactional
    public void disable(String username, String password, String code) {
        User user = load(username);
        requireEnabled(user);
        rateLimiter.check(user.getId());
        if (!passwordEncoder.matches(password, user.getPassword())) {
            rateLimiter.recordFailure(user.getId());
            throw new InvalidTwoFactorCodeException("Passwort oder Code ungültig");
        }
        verifyOrFail(user, code);
        clear(user);
        // Hinweis: Bestehende JWTs bleiben bis zum Ablauf gültig (siehe enable()).
    }

    @Transactional
    public List<String> regenerateRecoveryCodes(String username, String code) {
        User user = load(username);
        requireEnabled(user);
        verifyOrFail(user, code);
        return replaceRecoveryCodes(user);
    }

    @Transactional
    public AuthResponse completeLogin(String mfaToken, String code) {
        String username = mfaTokenService.parse(mfaToken);
        User user = userRepository.findByUsername(username).orElseThrow(InvalidMfaTokenException::new);
        if (!isEnabled(user) || !Boolean.TRUE.equals(user.getIsActive())) {
            throw new InvalidMfaTokenException();
        }
        verifyOrFail(user, code);
        String token = jwtUtil.generateToken(userDetailsService.loadUserByUsername(user.getUsername()));
        return new AuthResponse(token, user.getUsername(), user.getEmail());
    }

    /** Setzt die 2FA eines Nutzers zurück (Plattform-Admin, z. B. bei verlorenem Gerät). */
    @Transactional
    public void adminReset(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        clear(user);
        rateLimiter.reset(userId);
    }

    private void clear(User user) {
        user.setTotpSecret(null);
        user.setTotpEnabled(false);
        user.setTotpEnabledAt(null);
        user.setTotpLastUsedStep(null);
        userRepository.save(user);
        recoveryCodeRepository.deleteAllByUserId(user.getId());
    }

    private void verifyOrFail(User user, String code) {
        rateLimiter.check(user.getId());
        boolean ok = looksLikeTotp(code) ? consumeTotp(user, code) : consumeRecoveryCode(user, code);
        if (!ok) {
            rateLimiter.recordFailure(user.getId());
            throw new InvalidTwoFactorCodeException("Ungültiger Code");
        }
        rateLimiter.reset(user.getId());
    }

    private boolean consumeTotp(User user, String code) {
        if (user.getTotpSecret() == null || code == null) {
            return false;
        }
        long step = Totp.matchStep(cipher.decrypt(user.getTotpSecret()), code.trim(), clock.millis() / 1000);
        if (step < 0) {
            return false;
        }
        // Atomar: ein Zeitschritt (und jeder ältere) lässt sich nur einmal verbrauchen.
        if (userRepository.claimTotpStep(user.getId(), step) == 0) {
            return false;
        }
        user.setTotpLastUsedStep(step);
        return true;
    }

    private boolean consumeRecoveryCode(User user, String code) {
        if (code == null || code.isBlank()) {
            return false;
        }
        return recoveryCodeRepository.markUsed(user.getId(), hash(normalize(code)), LocalDateTime.now()) == 1;
    }

    private List<String> replaceRecoveryCodes(User user) {
        recoveryCodeRepository.deleteAllByUserId(user.getId());
        List<String> plain = new ArrayList<>();
        List<UserRecoveryCode> entities = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODE_COUNT; i++) {
            String c = randomRecoveryCode();
            plain.add(c);
            entities.add(UserRecoveryCode.builder().userId(user.getId()).codeHash(hash(normalize(c))).build());
        }
        recoveryCodeRepository.saveAll(entities);
        return plain;
    }

    private String randomRecoveryCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (i == 5) {
                sb.append('-');
            }
            sb.append(RECOVERY_ALPHABET.charAt(random.nextInt(RECOVERY_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static boolean looksLikeTotp(String code) {
        return code != null && code.trim().matches("\\d{6}");
    }

    private static String normalize(String code) {
        return code.trim().toLowerCase().replace("-", "").replace(" ", "");
    }

    static String hash(String normalized) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static boolean isEnabled(User u) {
        return Boolean.TRUE.equals(u.getTotpEnabled());
    }

    private void requireEnabled(User u) {
        if (!isEnabled(u)) {
            throw new IllegalStateException("Zwei-Faktor-Anmeldung ist nicht aktiv");
        }
    }

    private User load(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
