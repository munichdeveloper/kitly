package de.atstck.kitly.service;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StripeIdempotencyKeyTest {

    private final UUID tenantId = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Test
    void noKey_meansNoStripeIdempotency() {
        assertThat(StripeService.stripeIdempotencyKey(tenantId, "P", null)).isNull();
        assertThat(StripeService.stripeIdempotencyKey(tenantId, "P", " ")).isNull();
    }

    @Test
    void key_isScopedToTenantAndPlanAndDeterministic() {
        String key = StripeService.stripeIdempotencyKey(tenantId, "P", "pa_123");
        assertThat(key).matches("^checkout:[0-9a-f]{64}$");
        assertThat(StripeService.stripeIdempotencyKey(tenantId, "P", "pa_123")).isEqualTo(key);
        assertThat(StripeService.stripeIdempotencyKey(UUID.randomUUID(), "P", "pa_123")).isNotEqualTo(key);
        assertThat(StripeService.stripeIdempotencyKey(tenantId, "Q", "pa_123")).isNotEqualTo(key);
        assertThat(StripeService.stripeIdempotencyKey(tenantId, "P", "pa_124")).isNotEqualTo(key);
        // Trennzeichen im Plan oder Schlüssel dürfen nicht zu einer Kollision führen.
        assertThat(StripeService.stripeIdempotencyKey(tenantId, "A:B", "C"))
                .isNotEqualTo(StripeService.stripeIdempotencyKey(tenantId, "A", "B:C"));
    }

    @Test
    void longestValidKey_staysWithinStripesLimit() {
        // Review kitly#52: Tenant-UUID + DSB_POTENZIALANALYSE + 200 Zeichen ergaben vorher 267 Zeichen.
        String key = StripeService.stripeIdempotencyKey(UUID.randomUUID(), "DSB_POTENZIALANALYSE", "x".repeat(200));
        assertThat(key).hasSize(73);
        assertThat(key.length()).isLessThanOrEqualTo(255);
    }

    @Test
    void invalidKey_isRejected() {
        assertThatThrownBy(() -> StripeService.stripeIdempotencyKey(tenantId, "P", "a b"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StripeService.stripeIdempotencyKey(tenantId, "P", "x".repeat(201)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
