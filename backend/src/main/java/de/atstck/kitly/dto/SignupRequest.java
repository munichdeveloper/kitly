package de.atstck.kitly.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SignupRequest {
    
    @NotBlank
    @Size(min = 3, max = 50)
    private String username;
    
    @NotBlank
    @Size(max = 100)
    @Email
    private String email;
    
    @NotBlank
    @Size(min = 6, max = 100)
    private String password;
    
    private String firstName;
    
    private String lastName;

    private String companyName;

    private String appId;

    /** Optional: Bestätigung, als Unternehmer (§ 14 BGB) zu bestellen. {@code false} wird abgelehnt. */
    private Boolean businessCustomerConfirmed;

    /** Optional: Stand der akzeptierten Rechtstexte (AGB, AVV). */
    @Size(max = 32)
    private String acceptedTermsVersion;
}
