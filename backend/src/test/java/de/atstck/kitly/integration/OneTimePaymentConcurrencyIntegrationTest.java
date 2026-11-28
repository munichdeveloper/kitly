package de.atstck.kitly.integration;

import de.atstck.kitly.billing.checkout.OneTimePaymentService;
import de.atstck.kitly.entity.OneTimePayment;
import de.atstck.kitly.entity.Tenant;
import de.atstck.kitly.integration.builder.TenantTestBuilder;
import de.atstck.kitly.repository.OneTimePaymentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Review kitly#52: Webhook und Statusabfrage verbuchen dieselbe Einmalzahlung gleichzeitig, jeweils in einer
 * eigenen, echten Transaktion. Keine der beiden darf an einer Unique-Verletzung scheitern (sonst würde z. B. die
 * Webhook-Verarbeitung zurückgerollt), und es entsteht genau ein Eintrag.
 */
class OneTimePaymentConcurrencyIntegrationTest extends BaseIntegrationTest {

    @Autowired private OneTimePaymentService oneTimePaymentService;
    @Autowired private OneTimePaymentRepository oneTimePaymentRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void twoTransactionsRecordingTheSameCheckout_bothCommitAndStoreOneRow() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Tenant tenant = tenantRepository.save(TenantTestBuilder.aTenant()
                .withName("Beispiel GmbH " + suffix)
                .withSlug("beispiel-" + suffix)
                .build());
        String sessionId = "cs_test_concurrency" + suffix;
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        CountDownLatch firstInserted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        // Transaktion A (z. B. der Webhook): verbucht und hält die Transaktion offen.
        CompletableFuture<OneTimePayment> first = CompletableFuture.supplyAsync(() -> tx.execute(status -> {
            OneTimePayment payment = oneTimePaymentService.recordPaid(tenant.getId(), "DSB_POTENZIALANALYSE",
                    sessionId, "pi_test_1", 99000L, "eur");
            firstInserted.countDown();
            await(releaseFirst);
            return payment;
        }));
        assertThat(firstInserted.await(10, TimeUnit.SECONDS)).isTrue();

        // Transaktion B (z. B. die Statusabfrage): kollidiert mit dem noch nicht committeten Insert von A.
        CompletableFuture<OneTimePayment> second = CompletableFuture.supplyAsync(() -> tx.execute(status ->
                oneTimePaymentService.recordPaid(tenant.getId(), "DSB_POTENZIALANALYSE",
                        sessionId, "pi_test_1", 99000L, "eur")));

        Thread.sleep(300); // B wartet jetzt in der Datenbank auf A
        releaseFirst.countDown();

        OneTimePayment a = first.get(10, TimeUnit.SECONDS);
        OneTimePayment b = second.get(10, TimeUnit.SECONDS);

        assertThat(a.getId()).isEqualTo(b.getId());
        assertThat(oneTimePaymentRepository.findAll().stream()
                .filter(p -> sessionId.equals(p.getStripeCheckoutSessionId()))).hasSize(1);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("timeout");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
