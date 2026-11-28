package de.atstck.kitly.billing.checkout;

import de.atstck.kitly.entity.OneTimePayment;
import de.atstck.kitly.repository.OneTimePaymentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Verbucht bezahlte Einmalzahlungen (Stripe Checkout mit mode=payment). Idempotent je Checkout-Session:
 * Webhook und Statusabfrage können dieselbe Zahlung mehrfach und auch gleichzeitig melden, sie wird nur
 * einmal gespeichert. Die Kollision löst die Datenbank per {@code ON CONFLICT DO NOTHING}, damit ein
 * gleichzeitiger Insert nie erst beim Commit der äußeren Transaktion (z. B. der Webhook-Verarbeitung)
 * als Unique-Verletzung auffällt und diese zurückrollt.
 */
@Service
@Slf4j
public class OneTimePaymentService {

    private final OneTimePaymentRepository repository;

    public OneTimePaymentService(OneTimePaymentRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public OneTimePayment recordPaid(UUID tenantId, String planCode, String checkoutSessionId,
                                     String paymentIntentId, Long amountTotal, String currency) {
        int inserted = repository.insertIfAbsent(UUID.randomUUID(), tenantId, planCode, checkoutSessionId,
                paymentIntentId, amountTotal, currency, LocalDateTime.now());
        if (inserted > 0) {
            log.info("Einmalzahlung verbucht: tenant={}, plan={}, session={}", tenantId, planCode, checkoutSessionId);
        }
        return repository.findByStripeCheckoutSessionId(checkoutSessionId)
                .orElseThrow(() -> new IllegalStateException("Einmalzahlung nach Insert nicht gefunden: " + checkoutSessionId));
    }
}
