package de.atstck.kitly.billing.checkout;

import de.atstck.kitly.entity.OneTimePayment;
import de.atstck.kitly.repository.OneTimePaymentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Verbucht bezahlte Einmalzahlungen (Stripe Checkout mit mode=payment). Idempotent je Checkout-Session:
 * Webhook und Statusabfrage können dieselbe Zahlung mehrfach melden, sie wird nur einmal gespeichert.
 */
@Service
@Slf4j
public class OneTimePaymentService {

    private final OneTimePaymentRepository repository;

    public OneTimePaymentService(OneTimePaymentRepository repository) {
        this.repository = repository;
    }

    public OneTimePayment recordPaid(UUID tenantId, String planCode, String checkoutSessionId,
                                     String paymentIntentId, Long amountTotal, String currency) {
        Optional<OneTimePayment> existing = repository.findByStripeCheckoutSessionId(checkoutSessionId);
        if (existing.isPresent()) {
            return existing.get();
        }

        OneTimePayment payment = OneTimePayment.builder()
                .tenantId(tenantId)
                .planCode(planCode)
                .stripeCheckoutSessionId(checkoutSessionId)
                .stripePaymentIntentId(paymentIntentId)
                .amountTotal(amountTotal)
                .currency(currency)
                .paidAt(LocalDateTime.now())
                .build();
        try {
            OneTimePayment saved = repository.save(payment);
            log.info("Einmalzahlung verbucht: tenant={}, plan={}, session={}", tenantId, planCode, checkoutSessionId);
            return saved;
        } catch (DataIntegrityViolationException e) {
            // Gleichzeitig von Webhook und Statusabfrage gemeldet: der andere Aufruf hat gewonnen.
            return repository.findByStripeCheckoutSessionId(checkoutSessionId).orElseThrow(() -> e);
        }
    }
}
