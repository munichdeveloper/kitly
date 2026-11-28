package de.atstck.kitly.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Eine bezahlte Einmalzahlung aus Stripe Checkout (mode=payment). Je Checkout-Session genau ein Eintrag.
 */
@Entity
@Table(name = "one_time_payments")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OneTimePayment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "plan_code")
    private String planCode;

    @Column(name = "stripe_checkout_session_id", nullable = false, unique = true)
    private String stripeCheckoutSessionId;

    @Column(name = "stripe_payment_intent_id")
    private String stripePaymentIntentId;

    /** Betrag in der kleinsten Währungseinheit (Cent), wie Stripe ihn liefert. */
    @Column(name = "amount_total")
    private Long amountTotal;

    @Column(name = "currency")
    private String currency;

    @Column(name = "paid_at", nullable = false)
    private LocalDateTime paidAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
