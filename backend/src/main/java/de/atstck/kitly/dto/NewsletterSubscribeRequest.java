package de.atstck.kitly.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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
 * verraten, in welchem Zustand eine Adresse ist. Aus demselben Grund sind
 * Steuerzeichen verboten (PostgreSQL speichert z. B. kein NUL-Zeichen in Text).
 */
public class NewsletterSubscribeRequest {

    private static final String NO_CONTROL_CHARS = "^\\P{Cntrl}*$";
    private static final String NO_CONTROL_CHARS_MESSAGE = "Enthält unzulässige Zeichen";

    @NotBlank(message = "E-Mail ist erforderlich")
    @Email(message = "Ungültige E-Mail-Adresse")
    @Size(max = 255, message = "E-Mail ist zu lang")
    @Pattern(regexp = NO_CONTROL_CHARS, message = NO_CONTROL_CHARS_MESSAGE)
    private String email;

    @NotBlank(message = "Kanal ist erforderlich")
    @Size(max = 50, message = "Kanal ist zu lang")
    @Pattern(regexp = NO_CONTROL_CHARS, message = NO_CONTROL_CHARS_MESSAGE)
    private String channel;

    @Size(max = 100, message = "Vorname ist zu lang")
    @Pattern(regexp = NO_CONTROL_CHARS, message = NO_CONTROL_CHARS_MESSAGE)
    private String firstName;

    @Size(max = 100, message = "Nachname ist zu lang")
    @Pattern(regexp = NO_CONTROL_CHARS, message = NO_CONTROL_CHARS_MESSAGE)
    private String lastName;

    @Size(max = 10, message = "Sprache ist zu lang")
    @Pattern(regexp = NO_CONTROL_CHARS, message = NO_CONTROL_CHARS_MESSAGE)
    private String locale;
}
