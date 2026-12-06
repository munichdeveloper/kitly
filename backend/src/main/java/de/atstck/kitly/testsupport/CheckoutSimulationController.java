package de.atstck.kitly.testsupport;

import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import de.atstck.kitly.billing.checkout.StripeCheckoutGateway;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Nur für Testinstanzen (kitly#60): Endpunkt zum Simulieren einer bezahlten Stripe-Test-Checkout-Session.
 * Existiert nur mit {@code kitly.test-support.checkout-simulation.enabled=true}; sonst 404.
 * Ersetzt nur Stripes Aussage „bezahlt“ in der Statusabfrage. Rollenprüfung, Tenant-Zuordnung und
 * Verbuchen laufen dort unverändert.
 */
@RestController
@RequestMapping("/api/test-support")
@ConditionalOnProperty(prefix = CheckoutSimulation.PROPERTY_PREFIX, name = "enabled", havingValue = "true")
public class CheckoutSimulationController {

    static final String KEY_HEADER = "X-Kitly-Test-Support-Key";
    private static final Pattern TEST_SESSION_ID = Pattern.compile("^cs_test_[A-Za-z0-9]{10,255}$");

    private final CheckoutSimulation simulation;
    private final StripeCheckoutGateway checkoutGateway;

    public CheckoutSimulationController(CheckoutSimulation simulation, StripeCheckoutGateway checkoutGateway) {
        this.simulation = simulation;
        this.checkoutGateway = checkoutGateway;
    }

    @PostMapping("/checkout/{sessionId}/simulate-paid")
    public ResponseEntity<?> simulatePaid(@PathVariable String sessionId,
                                          @RequestHeader(value = KEY_HEADER, required = false) String key) throws StripeException {
        // Im Live-Betrieb so tun, als gäbe es den Endpunkt nicht.
        if (!simulation.testModeActive()) {
            return ResponseEntity.notFound().build();
        }
        if (!simulation.authorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
        }
        if (sessionId == null || !TEST_SESSION_ID.matcher(sessionId).matches()) {
            return ResponseEntity.notFound().build();
        }

        Session session;
        try {
            session = checkoutGateway.retrieve(sessionId);
        } catch (InvalidRequestException e) {
            return ResponseEntity.notFound().build();
        }
        if (!simulation.eligible(session)) {
            return ResponseEntity.notFound().build();
        }

        simulation.markPaid(session);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sessionId", session.getId());
        body.put("simulated", true);
        String successUrl = session.getSuccessUrl();
        if (successUrl != null) {
            body.put("successUrl", successUrl.replace("{CHECKOUT_SESSION_ID}", session.getId()));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }
}
