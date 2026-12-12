package de.atstck.kitly.twofactor;

import de.atstck.kitly.dto.AuthResponse;
import de.atstck.kitly.entity.User;
import de.atstck.kitly.repository.UserRepository;
import de.atstck.kitly.security.CustomUserDetailsService;
import de.atstck.kitly.security.JwtUtil;
import de.atstck.kitly.twofactor.TwoFactorDtos.SetupResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TwoFactorServiceTest {

    private static final String JWT_SECRET = "test-secret-key-for-jwt-token-signing-only-for-tests-0123456789abcdef";
    private static final long T0 = 1_700_000_000L;

    private UserRepository userRepository;
    private UserRecoveryCodeRepository recoveryRepo;
    private MfaTokenService mfaTokenService;
    private TwoFactorRateLimiter limiter;
    private TotpSecretCipher cipher;
    private TwoFactorService service;
    private JwtUtil jwtUtil;
    private CustomUserDetailsService uds;
    private PasswordEncoder encoder;
    private User user;
    private final Set<String> usedHashes = new HashSet<>();
    private Set<String> storedHashes = new HashSet<>();
    private Clock clock;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        recoveryRepo = mock(UserRecoveryCodeRepository.class);
        jwtUtil = mock(JwtUtil.class);
        uds = mock(CustomUserDetailsService.class);
        encoder = new BCryptPasswordEncoder(4);
        cipher = new TotpSecretCipher("not-a-real-key-for-tests-0123456789abcdef-xyz");
        mfaTokenService = new MfaTokenService(JWT_SECRET);
        limiter = new TwoFactorRateLimiter();
        clock = Clock.fixed(Instant.ofEpochSecond(T0), ZoneOffset.UTC);
        mfaTokenService.setClock(clock);
        limiter.setClock(clock);
        service = new TwoFactorService(userRepository, recoveryRepo, cipher, mfaTokenService, limiter,
                encoder, uds, jwtUtil, "Kitly");
        service.setClock(clock);

        user = User.builder().id(UUID.randomUUID()).username("alice").email("alice@example.test")
                .password(encoder.encode("not-a-real-password")).isActive(true).build();
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user));
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(userRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        // atomarer Schritt-Verbrauch wie in der DB
        when(userRepository.claimTotpStep(eq(user.getId()), anyLong())).thenAnswer(i -> {
            long step = i.getArgument(1);
            if (user.getTotpLastUsedStep() != null && user.getTotpLastUsedStep() >= step) {
                return 0;
            }
            user.setTotpLastUsedStep(step);
            return 1;
        });
        doAnswer(i -> {
            storedHashes.clear();
            usedHashes.clear();
            return null;
        }).when(recoveryRepo).deleteAllByUserId(any());
        when(recoveryRepo.saveAll(anyList())).thenAnswer(i -> {
            for (UserRecoveryCode c : i.<List<UserRecoveryCode>>getArgument(0)) {
                storedHashes.add(c.getCodeHash());
            }
            return i.getArgument(0);
        });
        when(recoveryRepo.markUsed(any(), anyString(), any(LocalDateTime.class))).thenAnswer(i -> {
            String h = i.getArgument(1);
            return storedHashes.contains(h) && usedHashes.add(h) ? 1 : 0;
        });
        UserDetails details = org.springframework.security.core.userdetails.User.builder()
                .username("alice").password("x").authorities("ROLE_USER").build();
        when(uds.loadUserByUsername("alice")).thenReturn(details);
        when(jwtUtil.generateToken(details)).thenReturn("session-token");
    }

    private String currentCode() {
        return Totp.code(cipher.decrypt(user.getTotpSecret()), Totp.stepFor(clock.millis() / 1000));
    }

    private void advance(long seconds) {
        clock = Clock.offset(clock, java.time.Duration.ofSeconds(seconds));
        service.setClock(clock);
        mfaTokenService.setClock(clock);
        limiter.setClock(clock);
    }

    private List<String> enableTwoFactor() {
        service.setup("alice");
        List<String> codes = service.enable("alice", currentCode());
        advance(30); // nächster Zeitschritt, damit Folgeaktionen frische Codes nutzen
        return codes;
    }

    @Test
    void setupReturnsUriAndEncryptedSecretNotActive() {
        SetupResponse r = service.setup("alice");
        assertTrue(r.otpauthUri().startsWith("otpauth://totp/Kitly:alice%40example.test?secret=" + r.secret()));
        assertTrue(r.otpauthUri().contains("issuer=Kitly"));
        assertFalse(user.getTotpEnabled());
        assertNotEquals(r.secret(), user.getTotpSecret());
        assertFalse(user.getTotpSecret().contains(r.secret()));
        assertEquals(r.secret(), cipher.decrypt(user.getTotpSecret()));
    }

    @Test
    void enableWithInvalidCodeFails() {
        service.setup("alice");
        assertThrows(InvalidTwoFactorCodeException.class, () -> service.enable("alice", "000000".equals(currentCode()) ? "111111" : "000000"));
        assertFalse(user.getTotpEnabled());
    }

    @Test
    void enableWithValidCodeActivatesAndReturnsTenHashedRecoveryCodes() {
        service.setup("alice");
        List<String> codes = service.enable("alice", currentCode());
        assertTrue(user.getTotpEnabled());
        assertNotNull(user.getTotpEnabledAt());
        assertEquals(10, codes.size());
        assertEquals(10, new HashSet<>(codes).size());
        assertEquals(10, storedHashes.size());
        codes.forEach(c -> assertFalse(storedHashes.contains(c)));
    }

    @Test
    void enableAcceptsAdjacentWindow() {
        service.setup("alice");
        String prev = Totp.code(cipher.decrypt(user.getTotpSecret()), Totp.stepFor(T0) - 1);
        assertEquals(10, service.enable("alice", prev).size());
    }

    @Test
    void recoveryCodeWorksOnlyOnce() {
        List<String> codes = enableTwoFactor();
        String token = mfaTokenService.issue("alice");
        AuthResponse r = service.completeLogin(token, codes.get(0));
        assertEquals("session-token", r.getToken());
        assertThrows(InvalidTwoFactorCodeException.class, () -> service.completeLogin(token, codes.get(0)));
        // anderer Code geht weiterhin
        assertEquals("session-token", service.completeLogin(token, codes.get(1)).getToken());
    }

    @Test
    void totpCodeCannotBeReplayedInSameWindow() {
        enableTwoFactor();
        String token = mfaTokenService.issue("alice");
        String code = currentCode();
        assertEquals("session-token", service.completeLogin(token, code).getToken());
        assertThrows(InvalidTwoFactorCodeException.class, () -> service.completeLogin(token, code));
    }

    @Test
    void mfaTokenExpiresAfterFiveMinutes() {
        enableTwoFactor();
        String token = mfaTokenService.issue("alice");
        advance(5 * 60 + 1);
        assertThrows(InvalidMfaTokenException.class, () -> service.completeLogin(token, currentCode()));
    }

    @Test
    void sessionTokenIsNotAcceptedAsMfaTokenAndViceVersa() {
        enableTwoFactor();
        // Ein normales Session-JWT (anderer Schlüssel/Typ) taugt nicht als mfaToken
        String sessionLike = io.jsonwebtoken.Jwts.builder().subject("alice")
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(JWT_SECRET.getBytes()), io.jsonwebtoken.Jwts.SIG.HS512)
                .compact();
        assertThrows(InvalidMfaTokenException.class, () -> mfaTokenService.parse(sessionLike));
        // Der mfaToken ist mit dem Session-Schlüssel nicht lesbar (JwtUtil/Filter würden ihn ablehnen)
        String mfa = mfaTokenService.issue("alice");
        assertThrows(io.jsonwebtoken.JwtException.class, () -> io.jsonwebtoken.Jwts.parser()
                .verifyWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(JWT_SECRET.getBytes()))
                .build().parseSignedClaims(mfa));
    }

    @Test
    void blocksAfterFiveFailuresWithRetryAfter() {
        enableTwoFactor();
        String token = mfaTokenService.issue("alice");
        for (int i = 0; i < 5; i++) {
            assertThrows(InvalidTwoFactorCodeException.class, () -> service.completeLogin(token, "bad-code"));
        }
        TooManyTwoFactorAttemptsException ex = assertThrows(TooManyTwoFactorAttemptsException.class,
                () -> service.completeLogin(token, currentCode()));
        assertTrue(ex.getRetryAfterSeconds() > 0 && ex.getRetryAfterSeconds() <= 900);
        advance(15 * 60 + 1);
        assertEquals("session-token", service.completeLogin(mfaTokenService.issue("alice"), currentCode()).getToken());
    }

    @Test
    void disableNeedsPasswordAndCodeAndClearsEverything() {
        enableTwoFactor();
        assertThrows(InvalidTwoFactorCodeException.class, () -> service.disable("alice", "wrong-password", currentCode()));
        service.disable("alice", "not-a-real-password", currentCode());
        assertFalse(user.getTotpEnabled());
        assertNull(user.getTotpSecret());
        assertTrue(storedHashes.isEmpty());
    }

    @Test
    void disableAcceptsRecoveryCode() {
        List<String> codes = enableTwoFactor();
        service.disable("alice", "not-a-real-password", codes.get(3));
        assertFalse(user.getTotpEnabled());
    }

    @Test
    void regenerateInvalidatesOldCodes() {
        List<String> old = enableTwoFactor();
        List<String> fresh = service.regenerateRecoveryCodes("alice", currentCode());
        assertEquals(10, fresh.size());
        String token = mfaTokenService.issue("alice");
        assertThrows(InvalidTwoFactorCodeException.class, () -> service.completeLogin(token, old.get(0)));
        assertEquals("session-token", service.completeLogin(token, fresh.get(0)).getToken());
    }

    @Test
    void adminResetDisablesTwoFactor() {
        enableTwoFactor();
        service.adminReset(user.getId());
        assertFalse(user.getTotpEnabled());
        assertNull(user.getTotpSecret());
        assertTrue(storedHashes.isEmpty());
        assertThrows(InvalidMfaTokenException.class, () -> service.completeLogin(mfaTokenService.issue("alice"), "123456"));
    }

    @Test
    void missingEncryptionKeyFailsSetup() {
        TwoFactorService s = new TwoFactorService(userRepository, recoveryRepo, new TotpSecretCipher(""),
                mfaTokenService, limiter, encoder, uds, jwtUtil, "Kitly");
        assertThrows(IllegalStateException.class, () -> s.setup("alice"));
    }
}
