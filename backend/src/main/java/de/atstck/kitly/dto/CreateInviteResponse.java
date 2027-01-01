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
public class CreateInviteResponse {
    
    private UUID id;
    private UUID tenantId;
    private String email;
    private String role;
    private String token; // Immer leer: nur der Empfänger darf den Link kennen
    private LocalDateTime expiresAt;
}
