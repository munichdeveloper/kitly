package de.atstck.kitly.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AcceptInviteRequest {
    
    @NotBlank(message = "Token is required")
    @ToString.Exclude
    private String token;

    /** Nur für neue Benutzer; Regeln wie bei der Registrierung, geprüft im Service. */
    @ToString.Exclude
    private String password;

    @Size(max = 100)
    private String firstName;

    @Size(max = 100)
    private String lastName;
}
