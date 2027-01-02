package de.atstck.kitly.service;

import de.atstck.kitly.dto.AuthResponse;
import de.atstck.kitly.dto.LoginRequest;
import de.atstck.kitly.dto.SignupRequest;
import de.atstck.kitly.entity.EmailVerificationToken;
import de.atstck.kitly.entity.Role;
import de.atstck.kitly.entity.User;
import de.atstck.kitly.repository.EmailVerificationTokenRepository;
import de.atstck.kitly.repository.RoleRepository;
import de.atstck.kitly.repository.UserRepository;
import de.atstck.kitly.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private TenantService tenantService;
    @Mock
    private PlatformSettingService platformSettingService;
    @Mock
    private EmailVerificationTokenRepository emailVerificationTokenRepository;
    @Mock
    private EmailService emailService;

    @InjectMocks
    private AuthService authService;

    private User testUser;
    private Role userRole;

    @BeforeEach
    void setUp() {
        userRole = new Role();
        userRole.setName(Role.RoleName.ROLE_USER);

        testUser = User.builder()
                .id(UUID.randomUUID())
                .username("testuser")
                .email("test@example.com")
                .password("encodedPassword")
                .roles(Set.of(userRole))
                .isActive(true)
                .build();
    }

    @Test
    void login_Success() {
        // Given
        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setEmail("test@example.com");
        loginRequest.setPassword("password");

        Authentication authentication = mock(Authentication.class);
        UserDetails userDetails = mock(UserDetails.class);

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authentication);
        when(authentication.getPrincipal()).thenReturn(userDetails);
        when(jwtUtil.generateToken(userDetails)).thenReturn("jwt-token");
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));

        // When
        AuthResponse response = authService.login(loginRequest);

        // Then
        assertNotNull(response);
        assertEquals("jwt-token", response.getToken());
        assertEquals("testuser", response.getUsername());
        assertEquals("test@example.com", response.getEmail());

        verify(authenticationManager).authenticate(argThat(auth ->
            auth.getPrincipal().equals("test@example.com") && auth.getCredentials().equals("password")
        ));
    }

    @Test
    void login_withActiveTwoFactor_throwsMfaRequiredAndIssuesNoToken() {
        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setEmail("test@example.com");
        loginRequest.setPassword("password");
        testUser.setTotpEnabled(true);

        Authentication authentication = mock(Authentication.class);
        UserDetails userDetails = mock(UserDetails.class);
        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authentication);
        when(authentication.getPrincipal()).thenReturn(userDetails);
        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(testUser));

        de.atstck.kitly.twofactor.MfaRequiredException ex = assertThrows(
                de.atstck.kitly.twofactor.MfaRequiredException.class, () -> authService.login(loginRequest));

        assertEquals("testuser", ex.getUsername());
        verify(jwtUtil, never()).generateToken(any(UserDetails.class));
    }

    @Test
    void login_withWrongPassword_doesNotRevealTwoFactorState() {
        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setEmail("test@example.com");
        loginRequest.setPassword("wrong");

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenThrow(new org.springframework.security.authentication.BadCredentialsException("bad"));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.login(loginRequest));

        assertFalse(ex instanceof de.atstck.kitly.twofactor.MfaRequiredException);
        verify(jwtUtil, never()).generateToken(any(UserDetails.class));
    }

    @Test
    void signup_Success() {
        // Given
        SignupRequest signupRequest = new SignupRequest();
        signupRequest.setUsername("newuser");
        signupRequest.setEmail("new@example.com");
        signupRequest.setPassword("password");
        signupRequest.setFirstName("New");
        signupRequest.setLastName("User");

        when(userRepository.existsByUsername("newuser")).thenReturn(false);
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password")).thenReturn("encodedPassword");
        when(roleRepository.findByName(Role.RoleName.ROLE_USER)).thenReturn(Optional.of(userRole));
        when(jwtUtil.generateToken(any(UserDetails.class))).thenReturn("jwt-token");

        // When
        AuthResponse response = authService.signup(signupRequest);

        // Then
        assertNotNull(response);
        assertEquals("jwt-token", response.getToken());
        assertEquals("newuser", response.getUsername());
        assertEquals("new@example.com", response.getEmail());

        verify(userRepository).save(any(User.class));
        verify(tenantService).createTenant(any(), eq("newuser"));
    }

    @Test
    void signup_businessConfirmed_storesConfirmationOnUser() {
        SignupRequest request = businessSignupRequest(true);
        stubUserCreation();

        LocalDateTime before = LocalDateTime.now();
        authService.signup(request);
        LocalDateTime after = LocalDateTime.now();

        User saved = savedUser();
        assertBetween(saved.getBusinessCustomerConfirmedAt(), before, after);
        assertEquals("2027-01-01", saved.getAcceptedTermsVersion());
    }

    @Test
    void signup_businessConfirmedWithEmailVerification_keepsSignupTimeThroughVerifyEmail() {
        ReflectionTestUtils.setField(authService, "emailVerificationEnabled", true);
        ReflectionTestUtils.setField(authService, "tokenValidityHours", 24);
        SignupRequest request = businessSignupRequest(true);
        when(passwordEncoder.encode("password")).thenReturn("encodedPassword");

        LocalDateTime before = LocalDateTime.now();
        authService.signup(request);
        LocalDateTime after = LocalDateTime.now();

        ArgumentCaptor<EmailVerificationToken> captor = ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(emailVerificationTokenRepository).save(captor.capture());
        EmailVerificationToken token = captor.getValue();
        assertBetween(token.getBusinessCustomerConfirmedAt(), before, after);
        assertEquals("2027-01-01", token.getAcceptedTermsVersion());
        verify(userRepository, never()).save(any());

        // Verifizierung deutlich später: der Zeitpunkt der Registrierung muss erhalten bleiben
        LocalDateTime signupTime = before.minusHours(5);
        token.setBusinessCustomerConfirmedAt(signupTime);
        when(emailVerificationTokenRepository.findByToken(token.getToken())).thenReturn(Optional.of(token));
        when(roleRepository.findByName(Role.RoleName.ROLE_USER)).thenReturn(Optional.of(userRole));

        authService.verifyEmail(token.getToken());

        User saved = savedUser();
        assertEquals(signupTime, saved.getBusinessCustomerConfirmedAt());
        assertEquals("2027-01-01", saved.getAcceptedTermsVersion());
    }

    @Test
    void signup_businessNotConfirmed_isRejectedWithoutUserOrToken() {
        SignupRequest request = businessSignupRequest(false);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.signup(request));

        assertTrue(ex.getMessage().contains("business customers"));
        verifyNoInteractions(userRepository, emailVerificationTokenRepository, emailService, tenantService);
    }

    @Test
    void signup_withoutBusinessConfirmation_leavesFieldsNull() {
        SignupRequest request = businessSignupRequest(null);
        stubUserCreation();

        authService.signup(request);

        User saved = savedUser();
        assertNull(saved.getBusinessCustomerConfirmedAt());
        assertNull(saved.getAcceptedTermsVersion());
    }

    private SignupRequest businessSignupRequest(Boolean confirmed) {
        SignupRequest request = new SignupRequest();
        request.setUsername("newuser");
        request.setEmail("new@example.com");
        request.setPassword("password");
        request.setBusinessCustomerConfirmed(confirmed);
        request.setAcceptedTermsVersion("2027-01-01");
        return request;
    }

    private void stubUserCreation() {
        when(passwordEncoder.encode("password")).thenReturn("encodedPassword");
        when(roleRepository.findByName(Role.RoleName.ROLE_USER)).thenReturn(Optional.of(userRole));
    }

    private User savedUser() {
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        return captor.getValue();
    }

    private void assertBetween(LocalDateTime actual, LocalDateTime from, LocalDateTime to) {
        assertNotNull(actual);
        assertFalse(actual.isBefore(from));
        assertFalse(actual.isAfter(to));
    }
}

