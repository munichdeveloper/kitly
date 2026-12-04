package de.atstck.kitly.controller;

import de.atstck.kitly.dto.NewsletterSubscribeRequest;
import de.atstck.kitly.service.NewsletterService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/newsletter")
public class NewsletterController {

    private static final Logger LOGGER = LoggerFactory.getLogger(NewsletterController.class);

    private final NewsletterService newsletterService;

    public NewsletterController(NewsletterService newsletterService) {
        this.newsletterService = newsletterService;
    }

    /**
     * Newsletter abonnieren
     * POST /api/newsletter/subscribe
     */
    @PostMapping("/subscribe")
    public ResponseEntity<?> subscribe(@Valid @RequestBody NewsletterSubscribeRequest request) {
        try {
            newsletterService.subscribe(
                    request.getEmail(),
                    request.getChannel(),
                    request.getFirstName(),
                    request.getLastName(),
                    request.getLocale()
            );

            // Bewusst ohne Daten des Abonnements: sonst ließe sich über die
            // Anmeldung abfragen, ob und mit welchem Namen eine Adresse eingetragen ist.
            return ResponseEntity.ok(Map.of(
                    "message", "Bitte bestätige die Anmeldung über den Link in der E-Mail.",
                    "success", true
            ));
        } catch (Exception e) {
            LOGGER.error("Newsletter-Anmeldung fehlgeschlagen", e);
            return serverError();
        }
    }

    /**
     * Newsletter-Abonnement bestätigen (Double Opt-In)
     * GET /api/newsletter/confirm/{token}
     */
    @GetMapping("/confirm/{token}")
    public ResponseEntity<?> confirmSubscription(@PathVariable String token) {
        try {
            boolean success = newsletterService.confirmSubscription(token);
            if (success) {
                return ResponseEntity.ok(Map.of(
                        "message", "Ihr Newsletter-Abonnement wurde erfolgreich bestätigt",
                        "success", true
                ));
            } else {
                return ResponseEntity.badRequest().body(Map.of(
                        "message", "Ungültiger oder abgelaufener Bestätigungs-Link",
                        "success", false
                ));
            }
        } catch (Exception e) {
            LOGGER.error("Bestätigung der Newsletter-Anmeldung fehlgeschlagen", e);
            return serverError();
        }
    }

    /**
     * Newsletter abmelden (mit Unsubscribe-Token)
     * GET /api/newsletter/unsubscribe/{token}
     */
    @GetMapping("/unsubscribe/{token}")
    public ResponseEntity<?> unsubscribeByToken(@PathVariable String token) {
        try {
            boolean success = newsletterService.unsubscribeByToken(token);
            if (success) {
                return ResponseEntity.ok(Map.of(
                        "message", "Sie wurden erfolgreich vom Newsletter abgemeldet",
                        "success", true
                ));
            } else {
                return ResponseEntity.badRequest().body(Map.of(
                        "message", "Ungültiger oder bereits verwendeter Abmelde-Link",
                        "success", false
                ));
            }
        } catch (Exception e) {
            LOGGER.error("Newsletter-Abmeldung per Token fehlgeschlagen", e);
            return serverError();
        }
    }

    /**
     * Generische Antwort bei unerwarteten Fehlern: keine internen Details nach außen.
     */
    private static ResponseEntity<Map<String, Object>> serverError() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                "message", "Die Anfrage konnte gerade nicht verarbeitet werden. Bitte später erneut versuchen.",
                "success", false
        ));
    }
}
