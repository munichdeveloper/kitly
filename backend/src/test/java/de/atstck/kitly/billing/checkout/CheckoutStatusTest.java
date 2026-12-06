package de.atstck.kitly.billing.checkout;

import com.stripe.exception.InvalidRequestException;
import com.stripe.model.checkout.Session;
import de.atstck.kitly.billing.stripe.StripeConsistencyService;
import de.atstck.kitly.config.StripeConfig;
import de.atstck.kitly.dto.CheckoutStatusResponse;
import de.atstck.kitly.entitlement.PlanService;
import de.atstck.kitly.entity.OneTimePayment;
import de.atstck.kitly.repository.OneTimePaymentRepository;
import de.atstck.kitly.repository.TenantRepository;
import de.atstck.kitly.repository.UserRepository;
import de.atstck.kitly.service.PlatformSettingService;
import de.atstck.kitly.service.StripeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CheckoutStatusTest {

    @Mock private TenantRepository tenantRepository;
    @Mock private UserRepository userRepository;
    @Mock private StripeConfig stripeConfig;
    @Mock private PlatformSettingService platformSettingService;
    @Mock private PlanService planService;
    @Mock private StripeConsistencyService stripeConsistencyService;
    @Mock private StripeCheckoutGateway checkoutGateway;
    @Mock private OneTimePaymentService oneTimePaymentService;

    private StripeService stripeService;
    private final UUID tenantId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        stripeService = new StripeService(tenantRepository, userRepository, stripeConfig, platformSettingService,
                planService, stripeConsistencyService, checkoutGateway, oneTimePaymentService);
    }

    private Session session(String mode, String status, String paymentStatus, String sessionTenant) {
        Session session = new Session();
        session.setId("cs_test_abcdef123456");
        session.setMode(mode);
        session.setStatus(status);
        session.setPaymentStatus(paymentStatus);
        session.setAmountTotal(99000L);
        session.setCurrency("eur");
        session.setPaymentIntent("pi_test_1");
        session.setLivemode(false);
        session.setMetadata(Map.of("tenant_id", sessionTenant, "plan_code", "DSB_POTENZIALANALYSE"));
        return session;
    }

    @Test
    void paidOneTimeCheckout_isPaidAndRecorded() throws Exception {
        when(checkoutGateway.retrieve("cs_test_abcdef123456"))
                .thenReturn(session("payment", "complete", "paid", tenantId.toString()));

        CheckoutStatusResponse status = stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456");

        assertThat(status.isPaid()).isTrue();
        assertThat(status.getPlanCode()).isEqualTo("DSB_POTENZIALANALYSE");
        assertThat(status.getAmountTotal()).isEqualTo(99000L);
        assertThat(status.getCurrency()).isEqualTo("eur");
        assertThat(status.getTenantId()).isEqualTo(tenantId);
        verify(oneTimePaymentService).recordPaid(tenantId, "DSB_POTENZIALANALYSE", "cs_test_abcdef123456",
                "pi_test_1", 99000L, "eur");
    }

    @Test
    void openOrUnpaidCheckout_isNotPaidAndNotRecorded() throws Exception {
        when(checkoutGateway.retrieve(anyString()))
                .thenReturn(session("payment", "open", "unpaid", tenantId.toString()))
                .thenReturn(session("payment", "complete", "unpaid", tenantId.toString()))
                .thenReturn(session("payment", "expired", "unpaid", tenantId.toString()));

        for (int i = 0; i < 3; i++) {
            assertThat(stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456").isPaid()).isFalse();
        }
        verifyNoInteractions(oneTimePaymentService);
    }

    @Test
    void paidSubscriptionCheckout_isPaidButNotRecordedAsOneTimePayment() throws Exception {
        when(checkoutGateway.retrieve(anyString()))
                .thenReturn(session("subscription", "complete", "paid", tenantId.toString()));

        assertThat(stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456").isPaid()).isTrue();
        verifyNoInteractions(oneTimePaymentService);
    }

    @Test
    void checkoutOfAnotherTenant_isNotFound() throws Exception {
        when(checkoutGateway.retrieve(anyString()))
                .thenReturn(session("payment", "complete", "paid", UUID.randomUUID().toString()));

        assertThatThrownBy(() -> stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456"))
                .isInstanceOf(StripeService.CheckoutSessionNotFoundException.class);
        verifyNoInteractions(oneTimePaymentService);
    }

    @Test
    void unknownCheckoutAtStripe_isNotFound() throws Exception {
        when(checkoutGateway.retrieve(anyString()))
                .thenThrow(new InvalidRequestException("No such checkout.session", null, null, null, 404, null));

        assertThatThrownBy(() -> stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456"))
                .isInstanceOf(StripeService.CheckoutSessionNotFoundException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "cs_", "pi_test_abcdef123456", "cs_test_../../x", "cs_prod_abcdef123456"})
    void malformedSessionId_isNotFoundWithoutCallingStripe(String sessionId) throws Exception {
        assertThatThrownBy(() -> stripeService.getCheckoutStatus(tenantId, sessionId))
                .isInstanceOf(StripeService.CheckoutSessionNotFoundException.class);
        verifyNoInteractions(checkoutGateway);
    }

    @Test
    void testSessionWhileKitlyRunsLive_isRefusedAndNotRecorded() throws Exception {
        // Review kitly#52: Live-Betrieb, aber versehentlich Testschlüssel hinterlegt.
        when(stripeConfig.isLiveMode()).thenReturn(true);
        when(checkoutGateway.retrieve(anyString()))
                .thenReturn(session("payment", "complete", "paid", tenantId.toString()));

        assertThatThrownBy(() -> stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456"))
                .isInstanceOf(StripeService.CheckoutSessionNotFoundException.class);
        verifyNoInteractions(oneTimePaymentService);
    }

    @Test
    void liveSessionWhileKitlyRunsInTestMode_orUnknownLivemode_isRefused() throws Exception {
        Session live = session("payment", "complete", "paid", tenantId.toString());
        live.setLivemode(true);
        Session unknown = session("payment", "complete", "paid", tenantId.toString());
        unknown.setLivemode(null);
        when(checkoutGateway.retrieve(anyString())).thenReturn(live).thenReturn(unknown);

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456"))
                    .isInstanceOf(StripeService.CheckoutSessionNotFoundException.class);
        }
        verifyNoInteractions(oneTimePaymentService);
    }

    @Test
    void liveSessionInLiveMode_isPaid() throws Exception {
        when(stripeConfig.isLiveMode()).thenReturn(true);
        Session live = session("payment", "complete", "paid", tenantId.toString());
        live.setLivemode(true);
        when(checkoutGateway.retrieve(anyString())).thenReturn(live);

        assertThat(stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456").isPaid()).isTrue();
    }

    @Test
    void oneTimePaymentService_insertsOnlyIfAbsentAndReturnsTheStoredRow() {
        OneTimePaymentRepository repository = mock(OneTimePaymentRepository.class);
        OneTimePaymentService service = new OneTimePaymentService(repository);
        OneTimePayment stored = OneTimePayment.builder().stripeCheckoutSessionId("cs_test_1").build();
        when(repository.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(0);
        when(repository.findByStripeCheckoutSessionId("cs_test_1")).thenReturn(Optional.of(stored));

        assertThat(service.recordPaid(tenantId, "P", "cs_test_1", "pi", 1L, "eur")).isSameAs(stored);
        verify(repository).insertIfAbsent(any(), eq(tenantId), eq("P"), eq("cs_test_1"), eq("pi"), eq(1L), eq("eur"), any());
        verify(repository, never()).save(any());
    }

    // --- Testschalter (kitly#60) ---------------------------------------------------------------------

    private de.atstck.kitly.testsupport.CheckoutSimulation simulationMarking(Session session) {
        de.atstck.kitly.testsupport.CheckoutSimulation simulation = mock(de.atstck.kitly.testsupport.CheckoutSimulation.class);
        when(simulation.isSimulatedPaid(session)).thenReturn(true);
        stripeService.setCheckoutSimulation(simulation);
        return simulation;
    }

    @Test
    void simulatedOpenTestSession_isPaidSimulatedAndRecordedWithoutPaymentIntent() throws Exception {
        Session open = session("payment", "open", "unpaid", tenantId.toString());
        when(checkoutGateway.retrieve("cs_test_abcdef123456")).thenReturn(open);
        simulationMarking(open);

        CheckoutStatusResponse status = stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456");

        assertThat(status.isPaid()).isTrue();
        assertThat(status.isSimulated()).isTrue();
        assertThat(status.getStatus()).isEqualTo("complete");
        assertThat(status.getPaymentStatus()).isEqualTo("paid");
        verify(oneTimePaymentService).recordPaid(tenantId, "DSB_POTENZIALANALYSE", "cs_test_abcdef123456",
                null, 99000L, "eur");
    }

    @Test
    void simulatedSessionOfAnotherTenant_isStillNotFound() throws Exception {
        Session foreign = session("payment", "open", "unpaid", UUID.randomUUID().toString());
        when(checkoutGateway.retrieve(anyString())).thenReturn(foreign);
        stripeService.setCheckoutSimulation(mock(de.atstck.kitly.testsupport.CheckoutSimulation.class));

        assertThatThrownBy(() -> stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456"))
                .isInstanceOf(StripeService.CheckoutSessionNotFoundException.class);
        verifyNoInteractions(oneTimePaymentService);
    }

    @Test
    void withoutSimulationBean_openSessionStaysUnpaid() throws Exception {
        when(checkoutGateway.retrieve(anyString())).thenReturn(session("payment", "open", "unpaid", tenantId.toString()));

        CheckoutStatusResponse status = stripeService.getCheckoutStatus(tenantId, "cs_test_abcdef123456");

        assertThat(status.isPaid()).isFalse();
        assertThat(status.isSimulated()).isFalse();
        verifyNoInteractions(oneTimePaymentService);
    }
}
