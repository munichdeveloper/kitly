package de.atstck.kitly.repository;

import de.atstck.kitly.entity.OneTimePayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OneTimePaymentRepository extends JpaRepository<OneTimePayment, UUID> {
    Optional<OneTimePayment> findByStripeCheckoutSessionId(String stripeCheckoutSessionId);

    /**
     * Legt die Zahlung an, falls es für die Checkout-Session noch keine gibt. Die Kollision mit einem
     * gleichzeitigen Insert löst die Datenbank (ON CONFLICT DO NOTHING), ohne Unique-Verletzung und ohne
     * die umgebende Transaktion abzubrechen. Liefert 1, wenn eingefügt wurde, sonst 0.
     */
    @Modifying
    @Query(value = """
            INSERT INTO one_time_payments
                (id, tenant_id, plan_code, stripe_checkout_session_id, stripe_payment_intent_id, amount_total, currency, paid_at)
            VALUES (:id, :tenantId, :planCode, :sessionId, :paymentIntentId, :amountTotal, :currency, :paidAt)
            ON CONFLICT (stripe_checkout_session_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("id") UUID id,
                       @Param("tenantId") UUID tenantId,
                       @Param("planCode") String planCode,
                       @Param("sessionId") String sessionId,
                       @Param("paymentIntentId") String paymentIntentId,
                       @Param("amountTotal") Long amountTotal,
                       @Param("currency") String currency,
                       @Param("paidAt") LocalDateTime paidAt);
}
