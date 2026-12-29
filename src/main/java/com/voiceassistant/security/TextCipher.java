package com.voiceassistant.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Encrypts user text with AES-256-GCM before it reaches the database.
 * Stored format: {@code enc:v1:} followed by base64 of the nonce, the ciphertext and the tag.
 */
@Component
public class TextCipher {

    static final String PREFIX = "enc:v1:";

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public TextCipher(@Value("${app.encryption.key:}") String base64Key) {
        this.key = new SecretKeySpec(decodeKey(base64Key), "AES");
    }

    public String encrypt(String plainText) {
        if (plainText == null) {
            return null;
        }
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, nonce)
                    .doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] stored = ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
            return PREFIX + Base64.getEncoder().encodeToString(stored);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not encrypt text", e);
        }
    }

    /** Text saved before encryption was introduced has no prefix and is returned as it is. */
    public String decrypt(String storedText) {
        if (!isEncrypted(storedText)) {
            return storedText;
        }
        try {
            byte[] stored = Base64.getDecoder().decode(storedText.substring(PREFIX.length()));
            byte[] nonce = new byte[NONCE_BYTES];
            ByteBuffer buffer = ByteBuffer.wrap(stored).get(nonce);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            return new String(cipher(Cipher.DECRYPT_MODE, nonce).doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new IllegalStateException("Could not decrypt stored text. Is DATA_ENCRYPTION_KEY the right key?", e);
        }
    }

    public boolean isEncrypted(String storedText) {
        return storedText != null && storedText.startsWith(PREFIX);
    }

    private Cipher cipher(int mode, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        return cipher;
    }

    // Starting without a valid key would mean saving readable text, so the application refuses to start.
    private static byte[] decodeKey(String base64Key) {
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(base64Key == null ? "" : base64Key.trim());
        } catch (IllegalArgumentException e) {
            throw invalidKey();
        }
        if (decoded.length != KEY_BYTES) {
            throw invalidKey();
        }
        return decoded;
    }

    private static IllegalStateException invalidKey() {
        return new IllegalStateException(
                "DATA_ENCRYPTION_KEY must be 32 random bytes in base64. Create one with: openssl rand -base64 32");
    }
}
