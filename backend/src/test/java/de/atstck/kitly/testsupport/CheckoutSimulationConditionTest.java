package de.atstck.kitly.testsupport;

import de.atstck.kitly.billing.checkout.StripeCheckoutGateway;
import de.atstck.kitly.config.StripeConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Ohne Testschalter existieren weder Simulation noch Endpunkt; mit Schalter, aber ohne Schlüssel startet nichts. */
class CheckoutSimulationConditionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(StripeConfig.class, () -> mock(StripeConfig.class))
            .withBean(StripeCheckoutGateway.class, () -> mock(StripeCheckoutGateway.class))
            .withUserConfiguration(CheckoutSimulation.class, CheckoutSimulationController.class);

    @Test
    void absentByDefault() {
        runner.run(context -> {
            assertThat(context).doesNotHaveBean(CheckoutSimulation.class);
            assertThat(context).doesNotHaveBean(CheckoutSimulationController.class);
        });
    }

    @Test
    void absentWhenExplicitlyDisabled() {
        runner.withPropertyValues("kitly.test-support.checkout-simulation.enabled=false",
                        "kitly.test-support.key=" + CheckoutSimulationTest.KEY)
                .run(context -> {
                    assertThat(context).doesNotHaveBean(CheckoutSimulation.class);
                    assertThat(context).doesNotHaveBean(CheckoutSimulationController.class);
                });
    }

    @Test
    void enabledWithoutKey_failsToStart() {
        runner.withPropertyValues("kitly.test-support.checkout-simulation.enabled=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void enabledWithKey_providesSimulationAndEndpoint() {
        runner.withPropertyValues("kitly.test-support.checkout-simulation.enabled=true",
                        "kitly.test-support.key=" + CheckoutSimulationTest.KEY)
                .run(context -> {
                    assertThat(context).hasSingleBean(CheckoutSimulation.class);
                    assertThat(context).hasSingleBean(CheckoutSimulationController.class);
                });
    }
}
