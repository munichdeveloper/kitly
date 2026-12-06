package de.atstck.kitly.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Status einer konkreten Stripe-Checkout-Session. `paid` ist nur wahr, wenn die Session abgeschlossen
 * und bezahlt ist; Apps (z. B. dsb-new) binden ihre Freigabe an genau diese Bestellung.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CheckoutStatusResponse {
    private String sessionId;
    private UUID tenantId;
    private String planCode;
    /** Stripe-Modus der Session: "payment" (einmalig) oder "subscription". */
    private String mode;
    /** Stripe-Status der Session: "open", "complete" oder "expired". */
    private String status;
    /** Stripe-Zahlungsstatus: "paid", "unpaid" oder "no_payment_required". */
    private String paymentStatus;
    /** Betrag in Cent. */
    private Long amountTotal;
    private String currency;
    private boolean paid;
    /** Nur Testinstanzen (kitly#60): Zahlung wurde über den Testschalter simuliert. */
    private boolean simulated;
}
