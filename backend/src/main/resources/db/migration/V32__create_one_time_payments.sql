-- Einmalzahlungen aus Stripe Checkout (mode=payment), z. B. die DSB-Potenzialanalyse.
-- Bisher wurden sie nirgends verbucht: payment_intent.succeeded wird ignoriert und es entsteht keine Subscription.
CREATE TABLE one_time_payments (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    plan_code VARCHAR(50),
    stripe_checkout_session_id VARCHAR(255) NOT NULL UNIQUE,
    stripe_payment_intent_id VARCHAR(255),
    amount_total BIGINT,
    currency VARCHAR(10),
    paid_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_one_time_payments_tenant_id ON one_time_payments(tenant_id);
