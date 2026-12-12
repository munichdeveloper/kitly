package de.atstck.kitly.twofactor;

import de.atstck.kitly.controller.AuthController;
import de.atstck.kitly.dto.AuthResponse;
import de.atstck.kitly.dto.LoginRequest;
import de.atstck.kitly.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** HTTP-Verhalten von Login (ohne/mit 2FA), zweitem Schritt und Admin-Reset. */
class TwoFactorHttpTest {

    private AuthService authService;
    private TwoFactorService twoFactorService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        twoFactorService = mock(TwoFactorService.class);
        mvc = MockMvcBuilders.standaloneSetup(
                new AuthController(authService, twoFactorService),
                new TwoFactorController(twoFactorService)).build();
    }

    private static final String LOGIN_BODY = "{\"email\":\"alice@example.test\",\"password\":\"not-a-real-password\"}";

    @Test
    void login_withoutTwoFactor_returnsAuthResponseAsBefore() throws Exception {
        when(authService.login(any(LoginRequest.class)))
                .thenReturn(new AuthResponse("test-token", "alice", "alice@example.test"));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("test-token"))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.mfaRequired").doesNotExist());
        verify(twoFactorService, never()).issueMfaToken(any());
    }

    @Test
    void login_withTwoFactor_returnsMfaRequiredAndNoToken() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenThrow(new MfaRequiredException("alice"));
        when(twoFactorService.issueMfaToken("alice")).thenReturn("test-mfa-token");

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.mfaToken").value("test-mfa-token"))
                .andExpect(jsonPath("$.token").doesNotExist());
    }

    @Test
    void login_wrongPassword_stillBadRequest() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenThrow(new RuntimeException("Invalid email or password"));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mfaRequired").doesNotExist());
    }

    @Test
    void loginSecondStep_validCode_returnsAuthResponse() throws Exception {
        when(twoFactorService.completeLogin("test-mfa-token", "123456"))
                .thenReturn(new AuthResponse("test-token", "alice", "alice@example.test"));

        mvc.perform(post("/api/auth/login/2fa").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaToken\":\"test-mfa-token\",\"code\":\"123456\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("test-token"));
    }

    @Test
    void loginSecondStep_invalidOrExpiredMfaToken_is401() throws Exception {
        when(twoFactorService.completeLogin(eq("expired"), any())).thenThrow(new InvalidMfaTokenException());

        mvc.perform(post("/api/auth/login/2fa").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaToken\":\"expired\",\"code\":\"123456\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginSecondStep_wrongCode_is400() throws Exception {
        when(twoFactorService.completeLogin(any(), eq("000000"))).thenThrow(new InvalidTwoFactorCodeException("Ungültiger Code"));

        mvc.perform(post("/api/auth/login/2fa").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaToken\":\"test-mfa-token\",\"code\":\"000000\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginSecondStep_tooManyAttempts_is429WithRetryAfter() throws Exception {
        when(twoFactorService.completeLogin(any(), any())).thenThrow(new TooManyTwoFactorAttemptsException(321));

        mvc.perform(post("/api/auth/login/2fa").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mfaToken\":\"test-mfa-token\",\"code\":\"000000\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "321"));
    }

    @Test
    void adminReset_isRestrictedToPlatformAdmin() {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext(MethodSecurityConfig.class)) {
            TwoFactorController controller = ctx.getBean(TwoFactorController.class);
            TwoFactorService svc = ctx.getBean(TwoFactorService.class);
            UUID id = UUID.randomUUID();

            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "bob", "n/a", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            assertThrows(AccessDeniedException.class, () -> controller.adminReset(id));
            verify(svc, never()).adminReset(any());

            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "root", "n/a", List.of(new SimpleGrantedAuthority("ROLE_PLATFORM_ADMIN"))));
            controller.adminReset(id);
            verify(svc).adminReset(id);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Configuration
    @EnableMethodSecurity
    static class MethodSecurityConfig {
        @Bean
        TwoFactorService twoFactorService() {
            return mock(TwoFactorService.class);
        }

        @Bean
        TwoFactorController twoFactorController(TwoFactorService service) {
            return new TwoFactorController(service);
        }
    }
}
