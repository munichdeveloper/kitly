package de.atstck.kitly.twofactor;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Date;

/**
 * Kurzlebiges Token (5 Minuten) zwischen Passwort- und 2FA-Schritt.
 * Es wird mit einem eigenen, abgeleiteten Schlüssel signiert, den JwtUtil/JwtAuthenticationFilter nicht kennen.
 * Dadurch akzeptiert kein anderer Endpunkt (auch nicht switch-tenant) dieses Token als Session.
 */
@Component
public class MfaTokenService {

    public static final long VALIDITY_MILLIS = 5 * 60 * 1000L;
    private static final String TYPE = "mfa";

    private final String jwtSecret;
    private Clock clock = Clock.systemUTC();

    public MfaTokenService(@Value("${jwt.secret}") String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    void setClock(Clock clock) {
        this.clock = clock;
    }

    public String issue(String username) {
        long now = clock.millis();
        return Jwts.builder()
                .subject(username)
                .claim("typ", TYPE)
                .issuedAt(new Date(now))
                .expiration(new Date(now + VALIDITY_MILLIS))
                .signWith(key(), Jwts.SIG.HS512)
                .compact();
    }

    /** @return Benutzername oder wirft {@link InvalidMfaTokenException} */
    public String parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key())
                    .clock(() -> new Date(clock.millis()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!TYPE.equals(claims.get("typ", String.class)) || claims.getSubject() == null) {
                throw new InvalidMfaTokenException();
            }
            return claims.getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            throw new InvalidMfaTokenException();
        }
    }

    private SecretKey key() {
        try {
            byte[] k = MessageDigest.getInstance("SHA-512")
                    .digest(("kitly-mfa-token:" + jwtSecret).getBytes(StandardCharsets.UTF_8));
            return Keys.hmacShaKeyFor(k);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
