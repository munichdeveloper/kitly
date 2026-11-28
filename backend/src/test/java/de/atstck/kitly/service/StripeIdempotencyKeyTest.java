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
    void key_isScopedToTenantAndPlan() {
        assertThat(StripeService.stripeIdempotencyKey(tenantId, "P", "pa_123"))
                .isEqualTo("checkout:00000000-0000-0000-0000-000000000001:P:pa_123");
        assertThat(StripeService.stripeIdempotencyKey(UUID.randomUUID(), "P", "pa_123"))
                .isNotEqualTo(StripeService.stripeIdempotencyKey(tenantId, "P", "pa_123"));
    }

    @Test
    void invalidKey_isRejected() {
        assertThatThrownBy(() -> StripeService.stripeIdempotencyKey(tenantId, "P", "a b"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StripeService.stripeIdempotencyKey(tenantId, "P", "x".repeat(201)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
