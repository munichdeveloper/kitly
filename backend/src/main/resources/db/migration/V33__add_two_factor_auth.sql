-- Zwei-Faktor-Anmeldung (TOTP, RFC 6238) mit Recovery-Codes (kitly#61).
-- totp_secret wird anwendungsseitig mit einem Server-Schlüssel verschlüsselt (AES-GCM), nie im Klartext gespeichert.
ALTER TABLE users ADD COLUMN totp_secret VARCHAR(512);
ALTER TABLE users ADD COLUMN totp_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN totp_enabled_at TIMESTAMP WITHOUT TIME ZONE;
-- Letzter verbrauchter TOTP-Zeitschritt: verhindert Wiederverwendung (Replay) eines Codes.
ALTER TABLE users ADD COLUMN totp_last_used_step BIGINT;

CREATE TABLE user_recovery_codes (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    code_hash VARCHAR(128) NOT NULL,
    used_at TIMESTAMP WITHOUT TIME ZONE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_user_recovery_codes_user_id ON user_recovery_codes(user_id);
CREATE UNIQUE INDEX uq_user_recovery_codes_user_hash ON user_recovery_codes(user_id, code_hash);
