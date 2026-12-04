package de.atstck.kitly.integration;

import de.atstck.kitly.entity.NewsletterSubscription;
import de.atstck.kitly.repository.NewsletterSubscriptionRepository;
import de.atstck.kitly.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Die Newsletter-Endpunkte dürfen ohne Login nur Anmelden, Bestätigen und
 * Abmelden per Token erlauben. Abonnentenlisten und Abfragen nach einzelnen
 * Adressen dürfen ohne Login keine Daten liefern.
 */
class NewsletterSecurityIntegrationTest extends BaseIntegrationTest {

    private static final String CHANNEL = "test-kanal";
    private static final String EMAIL = "max.mustermann@example.com";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private NewsletterSubscriptionRepository newsletterSubscriptionRepository;

    @MockitoBean
    private EmailService emailService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        newsletterSubscriptionRepository.deleteAll();
        newsletterSubscriptionRepository.save(NewsletterSubscription.builder()
                .email(EMAIL)
                .channel(CHANNEL)
                .firstName("Max")
                .lastName("Mustermann")
                .locale("de_DE")
                .active(true)
                .confirmed(true)
                .subscribedAt(LocalDateTime.now())
                .confirmedAt(LocalDateTime.now())
                .unsubscribeToken(UUID.randomUUID().toString())
                .confirmationToken(UUID.randomUUID().toString())
                .build());
    }

    @Test
    void abonnentenlisteIstOhneLoginNichtAbrufbar() throws Exception {
        assertBlockedWithoutData(mockMvc.perform(get("/api/newsletter/channel/" + CHANNEL + "/subscribers"))
                .andReturn());
    }

    @Test
    void abfragenNachEinzelnenAdressenSindOhneLoginNichtMoeglich() throws Exception {
        assertBlockedWithoutData(mockMvc.perform(get("/api/newsletter/subscriptions").param("email", EMAIL))
                .andReturn());
        assertBlockedWithoutData(mockMvc.perform(get("/api/newsletter/status")
                        .param("email", EMAIL).param("channel", CHANNEL))
                .andReturn());
    }

    @Test
    void abmeldenPerAdresseOhneTokenIstNichtMoeglich() throws Exception {
        assertBlockedWithoutData(mockMvc.perform(post("/api/newsletter/unsubscribe")
                        .param("email", EMAIL).param("channel", CHANNEL))
                .andReturn());

        assertThat(newsletterSubscriptionRepository.findByEmailAndChannel(EMAIL, CHANNEL))
                .get()
                .extracting(NewsletterSubscription::isActive)
                .isEqualTo(true);
    }

    @Test
    void anmeldenBleibtOeffentlichUndVerraetKeineDatenDesAbonnements() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/newsletter/subscribe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"channel\":\"" + CHANNEL + "\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(EMAIL).doesNotContain("Mustermann").doesNotContain("Max");
    }

    @Test
    void bestaetigenUndAbmeldenPerTokenBleibenOeffentlich() throws Exception {
        mockMvc.perform(get("/api/newsletter/confirm/" + UUID.randomUUID()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/newsletter/unsubscribe/" + UUID.randomUUID()))
                .andExpect(status().isBadRequest());

        String unsubscribeToken = newsletterSubscriptionRepository.findByEmailAndChannel(EMAIL, CHANNEL)
                .orElseThrow()
                .getUnsubscribeToken();
        mockMvc.perform(get("/api/newsletter/unsubscribe/" + unsubscribeToken))
                .andExpect(status().isOk());
    }

    private static void assertBlockedWithoutData(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).isIn(401, 403);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(EMAIL);
    }
}
