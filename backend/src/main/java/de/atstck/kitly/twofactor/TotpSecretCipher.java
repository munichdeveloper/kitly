package de.atstck.kitly.twofactor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/** Verschlüsselt TOTP-Secrets (AES-256-GCM) mit einem Server-Schlüssel aus der Property kitly.totp.encryption-key. */
@Component
public class TotpSecretCipher {

    private static final String PREFIX = "v1:";
    private static final int MIN_KEY_LENGTH = 32;
    private final SecureRandom random = new SecureRandom();
    private final String keyMaterial;

    public TotpSecretCipher(@Value("${kitly.totp.encryption-key:}") String keyMaterial) {
        this.keyMaterial = keyMaterial;
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            return PREFIX + Base64.getEncoder().encodeToString(all);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOTP-Secret konnte nicht verschlüsselt werden", e);
        }
    }

    public String decrypt(String stored) {
        try {
            if (stored == null || !stored.startsWith(PREFIX)) {
                throw new IllegalStateException("Unbekanntes Format des TOTP-Secrets");
            }
            byte[] all = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOTP-Secret konnte nicht entschlüsselt werden", e);
        }
    }

    private SecretKeySpec key() throws GeneralSecurityException {
        if (keyMaterial == null || keyMaterial.length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException(
                    "kitly.totp.encryption-key (KITLY_TOTP_ENCRYPTION_KEY) fehlt oder ist kürzer als 32 Zeichen");
        }
        byte[] k = MessageDigest.getInstance("SHA-256").digest(keyMaterial.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(k, "AES");
    }
}
