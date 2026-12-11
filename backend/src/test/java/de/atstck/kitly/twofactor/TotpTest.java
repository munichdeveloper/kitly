package de.atstck.kitly.twofactor;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class TotpTest {

    // RFC 6238 Anhang B (SHA1), Secret "12345678901234567890"; letzte 6 Ziffern der 8-stelligen Werte
    private static final String SECRET = Totp.base32Encode("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

    @Test
    void matchesRfc6238Vectors() {
        assertEquals("287082", Totp.code(SECRET, Totp.stepFor(59)));
        assertEquals("081804", Totp.code(SECRET, Totp.stepFor(1111111109L)));
        assertEquals("050471", Totp.code(SECRET, Totp.stepFor(1111111111L)));
        assertEquals("005924", Totp.code(SECRET, Totp.stepFor(1234567890L)));
    }

    @Test
    void base32RoundTrip() {
        byte[] data = {1, 2, 3, 4, 5, 6, 7, 8, 9, (byte) 0xff, 0x10};
        assertArrayEquals(data, Totp.base32Decode(Totp.base32Encode(data)));
        assertEquals("MFRGG", Totp.base32Encode("abc".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void acceptsPlusMinusOneWindowOnly() {
        long now = 1111111109L;
        long step = Totp.stepFor(now);
        assertEquals(step, Totp.matchStep(SECRET, Totp.code(SECRET, step), now));
        assertEquals(step - 1, Totp.matchStep(SECRET, Totp.code(SECRET, step - 1), now));
        assertEquals(step + 1, Totp.matchStep(SECRET, Totp.code(SECRET, step + 1), now));
        assertEquals(-1, Totp.matchStep(SECRET, Totp.code(SECRET, step - 2), now));
        assertEquals(-1, Totp.matchStep(SECRET, "abcdef", now));
    }
}
