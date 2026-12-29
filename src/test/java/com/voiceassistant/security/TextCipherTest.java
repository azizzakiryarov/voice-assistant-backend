package com.voiceassistant.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextCipherTest {

    private static final String KEY = "dGVzdC1vbmx5LWtleS0tbm90LWEtcmVhbC1zZWNyZXQ=";
    private static final String OTHER_KEY = "b3RoZXItdGVzdC1rZXktbm90LWEtcmVhbC1zZWNyZXQ=";

    private final TextCipher cipher = new TextCipher(KEY);

    @ParameterizedTest
    @ValueSource(strings = {"Skriv klart offerten", "Позвонить врачу", "اتصل بالطبيب", "", "Rad 1\nRad 2 🙂", "enc:v1:inte krypterad"})
    void restoresTextInAnyLanguage(String text) {
        String stored = cipher.encrypt(text);

        assertThat(stored).startsWith("enc:v1:").isNotEqualTo(text);
        assertThat(cipher.decrypt(stored)).isEqualTo(text);
    }

    @Test
    void storedValueDoesNotContainTheText() {
        assertThat(cipher.encrypt("Skriv klart offerten")).doesNotContain("offerten");
    }

    @Test
    void sameTextIsStoredDifferentlyEachTime() {
        assertThat(cipher.encrypt("Möte med Anna")).isNotEqualTo(cipher.encrypt("Möte med Anna"));
    }

    @Test
    void textSavedBeforeEncryptionIsStillReadable() {
        assertThat(cipher.decrypt("köpa kaffe")).isEqualTo("köpa kaffe");
    }

    @Test
    void missingTextStaysMissing() {
        assertThat(cipher.encrypt(null)).isNull();
        assertThat(cipher.decrypt(null)).isNull();
    }

    @Test
    void anotherKeyCannotReadTheText() {
        String stored = cipher.encrypt("Skriv klart offerten");

        assertThatThrownBy(() -> new TextCipher(OTHER_KEY).decrypt(stored))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DATA_ENCRYPTION_KEY");
    }

    @Test
    void changedTextIsRejected() {
        String stored = cipher.encrypt("Skriv klart offerten");
        char last = stored.charAt(stored.length() - 3);
        String changed = stored.substring(0, stored.length() - 3) + (last == 'A' ? 'B' : 'A')
                + stored.substring(stored.length() - 2);

        assertThatThrownBy(() -> cipher.decrypt(changed)).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "inte base64!", "Zm9yIGtvcnQ="})
    void refusesToStartWithoutAValidKey(String key) {
        assertThatThrownBy(() -> new TextCipher(key))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("openssl rand -base64 32");
    }
}
