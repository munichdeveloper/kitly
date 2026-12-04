package de.atstck.kitly.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
/**
 * Die Längen entsprechen den Spalten in newsletter_subscriptions (V29). Zu lange
 * Werte müssen hier abgewiesen werden und nicht erst beim Speichern: Ein bereits
 * bestätigtes Abo wird nicht neu gespeichert, ein Datenbankfehler würde also
 * verraten, in welchem Zustand eine Adresse ist.
 */
public class NewsletterSubscribeRequest {

    @NotBlank(message = "E-Mail ist erforderlich")
    @Email(message = "Ungültige E-Mail-Adresse")
    @Size(max = 255, message = "E-Mail ist zu lang")
    private String email;

    @NotBlank(message = "Kanal ist erforderlich")
    @Size(max = 50, message = "Kanal ist zu lang")
    private String channel;

    @Size(max = 100, message = "Vorname ist zu lang")
    private String firstName;

    @Size(max = 100, message = "Nachname ist zu lang")
    private String lastName;

    @Size(max = 10, message = "Sprache ist zu lang")
    private String locale;
}
