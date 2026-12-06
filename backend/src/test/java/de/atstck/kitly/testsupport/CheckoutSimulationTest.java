package de.atstck.kitly.testsupport;

import com.stripe.Stripe;
import com.stripe.model.checkout.Session;
import de.atstck.kitly.config.StripeConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CheckoutSimulationTest {

    static final String KEY = "k".repeat(40);

    private final StripeConfig stripeConfig = mock(StripeConfig.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-06T12:00:00Z"));
    private final Clock clock = new Clock() {
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private String previousApiKey;
    private CheckoutSimulation simulation;

    @BeforeEach
    void setUp() {
        previousApiKey = Stripe.apiKey;
        Stripe.apiKey = "sk_test_123";
        when(stripeConfig.isLiveMode()).thenReturn(false);
        simulation = new CheckoutSimulation(stripeConfig, KEY, clock);
    }

    @AfterEach
    void tearDown() {
        Stripe.apiKey = previousApiKey;
    }

    static Session session(Boolean livemode) {
        Session session = new Session();
        session.setId("cs_test_abcdef123456");
        session.setLivemode(livemode);
        return session;
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"zu-kurz", "                                        "})
    void refusesToStartWithoutStrongKey(String key) {
        assertThatThrownBy(() -> new CheckoutSimulation(stripeConfig, key, clock))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void authorizesOnlyTheConfiguredKey() {
        assertThat(simulation.authorized(KEY)).isTrue();
        assertThat(simulation.authorized(KEY + "x")).isFalse();
        assertThat(simulation.authorized("falsch")).isFalse();
        assertThat(simulation.authorized(null)).isFalse();
    }

    @Test
    void markedTestSession_isSimulatedPaid() {
        simulation.markPaid(session(false));
        assertThat(simulation.isSimulatedPaid(session(false))).isTrue();
    }

    @Test
    void unmarkedSession_isNotSimulatedPaid() {
        assertThat(simulation.isSimulatedPaid(session(false))).isFalse();
    }

    @Test
    void markExpiresAfterTtl() {
        simulation.markPaid(session(false));
        now.set(now.get().plus(CheckoutSimulation.TTL));
        assertThat(simulation.isSimulatedPaid(session(false))).isFalse();
    }

    @Test
    void liveSession_canNeverBeMarkedOrPaid() {
        assertThat(simulation.eligible(session(true))).isFalse();
        assertThat(simulation.eligible(session(null))).isFalse();
        assertThatThrownBy(() -> simulation.markPaid(session(true))).isInstanceOf(IllegalStateException.class);
        assertThat(simulation.isSimulatedPaid(session(true))).isFalse();
    }

    @Test
    void kitlyInLiveMode_disablesEverything_evenForMarkedSessions() {
        simulation.markPaid(session(false));
        when(stripeConfig.isLiveMode()).thenReturn(true);

        assertThat(simulation.testModeActive()).isFalse();
        assertThat(simulation.isSimulatedPaid(session(false))).isFalse();
        assertThatThrownBy(() -> simulation.markPaid(session(false))).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sk_live_123", "rk_live_123", "pk_test_123", ""})
    void nonTestStripeKey_disablesEverything(String apiKey) {
        simulation.markPaid(session(false));
        Stripe.apiKey = apiKey;

        assertThat(simulation.testModeActive()).isFalse();
        assertThat(simulation.isSimulatedPaid(session(false))).isFalse();
    }

    @Test
    void restrictedTestKey_isAccepted() {
        Stripe.apiKey = "rk_test_123";
        assertThat(simulation.testModeActive()).isTrue();
    }
}
