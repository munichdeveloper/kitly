package de.atstck.kitly.billing.checkout;

import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.stereotype.Component;

/**
 * Dünne Hülle um die statischen Stripe-Aufrufe für Checkout-Sessions, damit sie in Tests ersetzbar sind.
 */
@Component
public class StripeCheckoutGateway {

    public Session create(SessionCreateParams params, String idempotencyKey) throws StripeException {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return Session.create(params);
        }
        RequestOptions options = RequestOptions.builder().setIdempotencyKey(idempotencyKey).build();
        return Session.create(params, options);
    }

    public Session retrieve(String sessionId) throws StripeException {
        return Session.retrieve(sessionId);
    }
}
