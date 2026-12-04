package de.atstck.kitly.integration;

import de.atstck.kitly.entity.NewsletterSubscription;
import de.atstck.kitly.repository.NewsletterSubscriptionRepository;
import de.atstck.kitly.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Die Newsletter-Endpunkte dürfen ohne Login nur Anmelden, Bestätigen und
 * Abmelden per Token erlauben. Abonnentenlisten und Abfragen nach einzelnen
 * Adressen dürfen ohne Login keine Daten liefern, und die Antworten der
 * Anmeldung dürfen nicht vom Zustand eines bestehenden Abos abhängen.
 */
class NewsletterSecurityIntegrationTest extends BaseIntegrationTest {

    private static final String CHANNEL = "test-kanal";
    private static final String CONFIRMED_EMAIL = "max.mustermann@example.com";
    private static final String PENDING_EMAIL = "erika.musterfrau@example.com";
    private static final String NEW_EMAIL = "neu.beispiel@example.com";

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
        newsletterSubscriptionRepository.save(subscription(CONFIRMED_EMAIL, "Max", "Mustermann", true));
        newsletterSubscriptionRepository.save(subscription(PENDING_EMAIL, "Erika", "Musterfrau", false));
    }

    @Test
    void abonnentenlisteIstOhneLoginNichtAbrufbar() throws Exception {
        assertBlockedWithoutData(mockMvc.perform(get("/api/newsletter/channel/" + CHANNEL + "/subscribers"))
                .andReturn());
    }

    @Test
    void abfragenNachEinzelnenAdressenSindOhneLoginNichtMoeglich() throws Exception {
        assertBlockedWithoutData(mockMvc.perform(get("/api/newsletter/subscriptions").param("email", CONFIRMED_EMAIL))
                .andReturn());
        assertBlockedWithoutData(mockMvc.perform(get("/api/newsletter/status")
                        .param("email", CONFIRMED_EMAIL).param("channel", CHANNEL))
                .andReturn());
    }

    @Test
    void abmeldenPerAdresseOhneTokenIstNichtMoeglich() throws Exception {
        assertBlockedWithoutData(mockMvc.perform(post("/api/newsletter/unsubscribe")
                        .param("email", CONFIRMED_EMAIL).param("channel", CHANNEL))
                .andReturn());

        assertThat(stored(CONFIRMED_EMAIL).isActive()).isTrue();
    }

    @Test
    void doubleOptInFunktioniertVonAnmeldungBisAbmeldung() throws Exception {
        // Anmelden: Antwort enthält genau Meldung und Erfolg, keine Daten des Abos
        mockMvc.perform(post("/api/newsletter/subscribe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(subscribeBody(NEW_EMAIL, "Neu")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").isString());

        NewsletterSubscription pending = stored(NEW_EMAIL);
        assertThat(pending.isActive()).isTrue();
        assertThat(pending.isConfirmed()).isFalse();
        assertThat(pending.getConfirmedAt()).isNull();

        // Den Token bestätigen, der an den Maildienst ging
        ArgumentCaptor<String> token = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendNewsletterConfirmation(
                eq(NEW_EMAIL), any(), eq(CHANNEL), token.capture(), any());
        assertThat(token.getValue()).isEqualTo(pending.getConfirmationToken());

        mockMvc.perform(get("/api/newsletter/confirm/" + token.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        NewsletterSubscription confirmed = stored(NEW_EMAIL);
        assertThat(confirmed.isActive()).isTrue();
        assertThat(confirmed.isConfirmed()).isTrue();
        assertThat(confirmed.getConfirmedAt()).isNotNull();

        // Abmelden per Token
        mockMvc.perform(get("/api/newsletter/unsubscribe/" + confirmed.getUnsubscribeToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        NewsletterSubscription unsubscribed = stored(NEW_EMAIL);
        assertThat(unsubscribed.isActive()).isFalse();
        assertThat(unsubscribed.getUnsubscribedAt()).isNotNull();
    }

    @Test
    void ungueltigeTokensWerdenAbgewiesen() throws Exception {
        mockMvc.perform(get("/api/newsletter/confirm/" + UUID.randomUUID()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/newsletter/unsubscribe/" + UUID.randomUUID()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anmeldungAntwortetUnabhaengigVomZustandDerAdresse() throws Exception {
        String neu = subscribeResponse(NEW_EMAIL, "Neu", 200);
        String ausstehend = subscribeResponse(PENDING_EMAIL, "Erika", 200);
        String bestaetigt = subscribeResponse(CONFIRMED_EMAIL, "Max", 200);

        assertThat(ausstehend).isEqualTo(neu);
        assertThat(bestaetigt).isEqualTo(neu);
        assertThat(neu + ausstehend + bestaetigt)
                .doesNotContain("@example.com")
                .doesNotContain("Mustermann")
                .doesNotContain("Musterfrau");
    }

    @Test
    void zuLangeEingabenErgebenUnabhaengigVomZustandDenselbenFehler() throws Exception {
        String zuLang = "x".repeat(101);
        String neu = subscribeResponse("noch.ein.beispiel@example.com", zuLang, 400);
        String ausstehend = subscribeResponse(PENDING_EMAIL, zuLang, 400);
        String bestaetigt = subscribeResponse(CONFIRMED_EMAIL, zuLang, 400);

        assertThat(ausstehend).isEqualTo(neu);
        assertThat(bestaetigt).isEqualTo(neu);
        assertThat(newsletterSubscriptionRepository.findByEmailAndChannel("noch.ein.beispiel@example.com", CHANNEL))
                .isEmpty();
        assertThat(stored(PENDING_EMAIL).getFirstName()).isEqualTo("Erika");
    }

    @Test
    void steuerzeichenErgebenUnabhaengigVomZustandDenselbenFehler() throws Exception {
        // JSON-Escape für ein NUL-Zeichen, das PostgreSQL in Textspalten nicht speichern kann
        String mitNul = "Max\\u0000";
        String neu = subscribeResponse("noch.ein.beispiel@example.com", mitNul, 400);
        String ausstehend = subscribeResponse(PENDING_EMAIL, mitNul, 400);
        String bestaetigt = subscribeResponse(CONFIRMED_EMAIL, mitNul, 400);

        assertThat(ausstehend).isEqualTo(neu);
        assertThat(bestaetigt).isEqualTo(neu);
        assertThat(newsletterSubscriptionRepository.findByEmailAndChannel("noch.ein.beispiel@example.com", CHANNEL))
                .isEmpty();
        assertThat(stored(PENDING_EMAIL).getFirstName()).isEqualTo("Erika");
    }

    private String subscribeResponse(String email, String firstName, int expectedStatus) throws Exception {
        return mockMvc.perform(post("/api/newsletter/subscribe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(subscribeBody(email, firstName)))
                .andExpect(status().is(expectedStatus))
                .andReturn()
                .getResponse()
                .getContentAsString()
                // Der Zeitstempel der Fehlerantwort unterscheidet sich naturgemäß, der Rest nicht.
                .replaceAll("\"timestamp\":\"[^\"]*\"", "\"timestamp\":\"-\"");
    }

    private static String subscribeBody(String email, String firstName) {
        return "{\"email\":\"" + email + "\",\"channel\":\"" + CHANNEL + "\",\"firstName\":\"" + firstName + "\"}";
    }

    private NewsletterSubscription stored(String email) {
        return newsletterSubscriptionRepository.findByEmailAndChannel(email, CHANNEL).orElseThrow();
    }

    private static NewsletterSubscription subscription(String email, String firstName, String lastName,
                                                       boolean confirmed) {
        return NewsletterSubscription.builder()
                .email(email)
                .channel(CHANNEL)
                .firstName(firstName)
                .lastName(lastName)
                .locale("de_DE")
                .active(true)
                .confirmed(confirmed)
                .subscribedAt(LocalDateTime.now())
                .confirmedAt(confirmed ? LocalDateTime.now() : null)
                .unsubscribeToken(UUID.randomUUID().toString())
                .confirmationToken(UUID.randomUUID().toString())
                .build();
    }

    private static void assertBlockedWithoutData(MvcResult result) throws Exception {
        assertThat(result.getResponse().getStatus()).isIn(401, 403);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(CONFIRMED_EMAIL);
    }
}
