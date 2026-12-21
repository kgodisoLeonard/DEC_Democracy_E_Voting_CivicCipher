package org.civiccipher;

import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

final class Security {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ITERATIONS = 600_000;
    private Security() {}
    static String sha256(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    static String key(String pepper, String type, String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((type + ":" + input).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    static String token() {
        byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    static boolean luhn(String value) {
        if (value == null || !value.matches("[0-9]{13}")) return false;
        int sum = 0; boolean doubleDigit = false;
        for (int i = value.length() - 1; i >= 0; i--) {
            int digit = value.charAt(i) - '0';
            if (doubleDigit) { digit *= 2; if (digit > 9) digit -= 9; }
            sum += digit; doubleDigit = !doubleDigit;
        }
        return sum % 10 == 0;
    }
    static String generatedId(int serial) {
        // Fictional prefix 9900 is intentionally not a valid SA date prefix.
        if (serial < 1 || serial > 100) throw new IllegalArgumentException("Invalid fixture index");
        String payload = "9900" + String.format(Locale.ROOT, "%08d", serial);
        for (int n = 0; n < 10; n++) if (luhn(payload + n)) return payload + n;
        throw new IllegalStateException();
    }
    static String password(String text) {
        byte[] salt = new byte[16]; RANDOM.nextBytes(salt);
        return ITERATIONS + ":" + HexFormat.of().formatHex(salt) + ":" + derive(text, salt, ITERATIONS);
    }
    private static String derive(String text, byte[] salt, int iterations) {
        var spec = new PBEKeySpec(text.toCharArray(), salt, iterations, 256);
        try { return HexFormat.of().formatHex(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded()); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
        finally { spec.clearPassword(); }
    }
    static boolean verify(String input, String stored) {
        try {
            String[] p = stored.split(":", -1);
            if (p.length != 3 || Integer.parseInt(p[0]) != ITERATIONS) return false;
            return MessageDigest.isEqual(derive(input, HexFormat.of().parseHex(p[1]), ITERATIONS).getBytes(StandardCharsets.US_ASCII),p[2].getBytes(StandardCharsets.US_ASCII));
        } catch (RuntimeException e) { return false; }
    }
}
