package de.atstck.kitly.testsupport;

import com.stripe.Stripe;
import com.stripe.model.checkout.Session;
import de.atstck.kitly.config.StripeConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nur für Testinstanzen (kitly#60): behandelt einzelne Stripe-Test-Checkout-Sessions als bezahlt, damit
 * automatisierte Tests den Ablauf nach der Zahlung prüfen können, ohne die Stripe-Bezahlseite zu bedienen
 * (Stripe blockt automatisierte Browser per hCaptcha).
 *
 * <p>Absicherung, jede Schicht für sich:
 * <ul>
 *   <li>Die Bean existiert nur mit {@code kitly.test-support.checkout-simulation.enabled=true}.</li>
 *   <li>Ohne Schlüssel mit mindestens 32 Zeichen startet Kitly nicht.</li>
 *   <li>Bei jedem Aufruf: Kitly im Stripe-Testmodus und aktiver Stripe-Schlüssel ist ein Testschlüssel.</li>
 *   <li>Die Session selbst muss {@code livemode=false} haben (von Stripe abgerufen).</li>
 *   <li>Markierungen liegen nur im Speicher und verfallen nach {@link #TTL}.</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(prefix = "kitly.test-support.checkout-simulation", name = "enabled", havingValue = "true")
@Slf4j
public class CheckoutSimulation {

    public static final String PROPERTY_PREFIX = "kitly.test-support.checkout-simulation";
    static final Duration TTL = Duration.ofHours(1);
    static final int MIN_KEY_LENGTH = 32;

    private final StripeConfig stripeConfig;
    private final byte[] key;
    private final Clock clock;
    private final Map<String, Instant> simulatedPaid = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public CheckoutSimulation(StripeConfig stripeConfig, @Value("${kitly.test-support.key:}") String key) {
        this(stripeConfig, key, Clock.systemUTC());
    }

    CheckoutSimulation(StripeConfig stripeConfig, String key, Clock clock) {
        if (key == null || key.trim().length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException(PROPERTY_PREFIX + ".enabled=true verlangt kitly.test-support.key "
                    + "(KITLY_TEST_SUPPORT_KEY) mit mindestens " + MIN_KEY_LENGTH + " Zeichen.");
        }
        this.stripeConfig = stripeConfig;
        this.key = key.trim().getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
        log.warn("TESTSCHALTER AKTIV: Checkout-Zahlungen lassen sich simulieren (kitly#60). Nie in Produktion einschalten.");
    }

    /** Konstanter Vergleich mit dem konfigurierten Testschlüssel. */
    public boolean authorized(String candidate) {
        if (candidate == null) {
            return false;
        }
        return MessageDigest.isEqual(key, candidate.trim().getBytes(StandardCharsets.UTF_8));
    }

    /** Kitly läuft im Stripe-Testmodus und der aktive Stripe-Schlüssel ist ein Testschlüssel. */
    public boolean testModeActive() {
        if (stripeConfig.isLiveMode()) {
            return false;
        }
        String apiKey = Stripe.apiKey;
        return apiKey != null && (apiKey.startsWith("sk_test_") || apiKey.startsWith("rk_test_"));
    }

    /** Darf diese (von Stripe abgerufene) Session simuliert werden? */
    public boolean eligible(Session session) {
        return session != null && Boolean.FALSE.equals(session.getLivemode()) && testModeActive();
    }

    /** Merkt die Session als bezahlt vor. Wirft, wenn sie nicht simuliert werden darf. */
    public void markPaid(Session session) {
        if (!eligible(session)) {
            throw new IllegalStateException("Session darf nicht simuliert werden");
        }
        simulatedPaid.put(session.getId(), clock.instant().plus(TTL));
        log.warn("TESTSCHALTER: Checkout-Session {} wird als bezahlt simuliert (gültig {}).", session.getId(), TTL);
    }

    /** Ist diese Session vorgemerkt, noch gültig und weiterhin eine Test-Session im Testmodus? */
    public boolean isSimulatedPaid(Session session) {
        if (session == null || session.getId() == null) {
            return false;
        }
        Instant until = simulatedPaid.get(session.getId());
        if (until == null) {
            return false;
        }
        if (!clock.instant().isBefore(until)) {
            simulatedPaid.remove(session.getId());
            return false;
        }
        return eligible(session);
    }
}
