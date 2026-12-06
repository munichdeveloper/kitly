package de.atstck.kitly.integration;

import de.atstck.kitly.testsupport.CheckoutSimulation;
import de.atstck.kitly.testsupport.CheckoutSimulationController;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Ohne ausdrücklich gesetzten Testschalter (Standard, also auch Produktion) gibt es weder die
 * Checkout-Simulation noch ihren Endpunkt (kitly#60).
 */
class CheckoutSimulationDisabledIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Test
    void simulationIsAbsentByDefault() throws Exception {
        assertThat(context.getBeanNamesForType(CheckoutSimulation.class)).isEmpty();
        assertThat(context.getBeanNamesForType(CheckoutSimulationController.class)).isEmpty();

        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mockMvc.perform(post("/api/test-support/checkout/cs_test_abcdef123456/simulate-paid")
                        .header("X-Kitly-Test-Support-Key", "x".repeat(40)))
                // Kein Handler vorhanden: Spring meldet NoResourceFoundException (der globale Handler macht daraus
                // heute für jeden unbekannten Pfad einen 500er). Entscheidend: es gibt keine erfolgreiche Antwort.
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotBetween(200, 299))
                .andExpect(result -> assertThat(result.getResolvedException())
                        .isInstanceOf(org.springframework.web.servlet.resource.NoResourceFoundException.class));
    }
}
