package de.atstck.kitly.testsupport;

import com.stripe.Stripe;
import com.stripe.exception.InvalidRequestException;
import com.stripe.model.checkout.Session;
import de.atstck.kitly.billing.checkout.StripeCheckoutGateway;
import de.atstck.kitly.config.StripeConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static de.atstck.kitly.testsupport.CheckoutSimulationTest.KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class CheckoutSimulationControllerTest {

    private static final String ID = "cs_test_abcdef123456";

    private final StripeConfig stripeConfig = mock(StripeConfig.class);
    private final StripeCheckoutGateway gateway = mock(StripeCheckoutGateway.class);
    private String previousApiKey;
    private CheckoutSimulation simulation;
    private CheckoutSimulationController controller;

    @BeforeEach
    void setUp() {
        previousApiKey = Stripe.apiKey;
        Stripe.apiKey = "sk_test_123";
        when(stripeConfig.isLiveMode()).thenReturn(false);
        simulation = new CheckoutSimulation(stripeConfig, KEY, java.time.Clock.systemUTC());
        controller = new CheckoutSimulationController(simulation, gateway);
    }

    @AfterEach
    void tearDown() {
        Stripe.apiKey = previousApiKey;
    }

    private Session session(boolean livemode) {
        Session session = CheckoutSimulationTest.session(livemode);
        session.setSuccessUrl("https://dsb.test.example/zahlung/success?session_id={CHECKOUT_SESSION_ID}");
        return session;
    }

    @Test
    void marksTestSessionAndReturnsSuccessUrl() throws Exception {
        when(gateway.retrieve(ID)).thenReturn(session(false));

        ResponseEntity<?> response = controller.simulatePaid(ID, KEY);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        @SuppressWarnings("unchecked") Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertThat(body)
                .containsEntry("successUrl", "https://dsb.test.example/zahlung/success?session_id=" + ID)
                .containsEntry("simulated", true);
        assertThat(simulation.isSimulatedPaid(session(false))).isTrue();
    }

    @Test
    void wrongKey_is401_withoutCallingStripe() throws Exception {
        assertThat(controller.simulatePaid(ID, "falsch").getStatusCode().value()).isEqualTo(401);
        assertThat(controller.simulatePaid(ID, null).getStatusCode().value()).isEqualTo(401);
        verifyNoInteractions(gateway);
    }

    @Test
    void kitlyInLiveMode_is404_evenWithCorrectKey() throws Exception {
        when(stripeConfig.isLiveMode()).thenReturn(true);
        assertThat(controller.simulatePaid(ID, KEY).getStatusCode().value()).isEqualTo(404);
        verifyNoInteractions(gateway);
    }

    @Test
    void liveStripeKey_is404() throws Exception {
        Stripe.apiKey = "sk_live_123";
        assertThat(controller.simulatePaid(ID, KEY).getStatusCode().value()).isEqualTo(404);
        verifyNoInteractions(gateway);
    }

    @Test
    void liveSession_is404_andNotMarked() throws Exception {
        when(gateway.retrieve(anyString())).thenReturn(session(true));
        assertThat(controller.simulatePaid(ID, KEY).getStatusCode().value()).isEqualTo(404);
        assertThat(simulation.isSimulatedPaid(session(false))).isFalse();
    }

    @Test
    void nonTestSessionId_is404_withoutCallingStripe() throws Exception {
        assertThat(controller.simulatePaid("cs_live_abcdef123456", KEY).getStatusCode().value()).isEqualTo(404);
        assertThat(controller.simulatePaid("cs_test_../x", KEY).getStatusCode().value()).isEqualTo(404);
        verifyNoInteractions(gateway);
    }

    @Test
    void unknownSession_is404() throws Exception {
        when(gateway.retrieve(anyString()))
                .thenThrow(new InvalidRequestException("No such checkout.session", null, null, null, 404, null));
        assertThat(controller.simulatePaid(ID, KEY).getStatusCode().value()).isEqualTo(404);
    }
}
