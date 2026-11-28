package de.atstck.kitly.repository;

import de.atstck.kitly.entity.OneTimePayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface OneTimePaymentRepository extends JpaRepository<OneTimePayment, UUID> {
    Optional<OneTimePayment> findByStripeCheckoutSessionId(String stripeCheckoutSessionId);
}
