package de.atstck.kitly.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MembershipResponse {
    
    private UUID id;
    private UUID userId;
    private String username;
    private String email;
    private String firstName;
    private String lastName;
    private String role;
    private String status;
    private LocalDateTime joinedAt;
    /** Nur für anfragende OWNER und ADMIN gefüllt, sonst null. */
    private Boolean twoFactorEnabled;
}
