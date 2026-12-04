package de.atstck.kitly.controller;

import de.atstck.kitly.dto.NewsletterSubscribeRequest;
import de.atstck.kitly.service.NewsletterService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/newsletter")
public class NewsletterController {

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
            return ResponseEntity.badRequest().body(Map.of(
                    "message", "Fehler beim Abonnieren des Newsletters"
            ));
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
            return ResponseEntity.badRequest().body(Map.of(
                    "message", "Fehler bei der Bestätigung: " + e.getMessage(),
                    "success", false
            ));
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
            return ResponseEntity.badRequest().body(Map.of(
                    "message", "Fehler beim Abmelden: " + e.getMessage(),
                    "success", false
            ));
        }
    }
}
