package com.voiceassistant.integration.google.login;

import com.voiceassistant.security.EncryptedTextConverter;
import com.voiceassistant.security.TextCipher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs against a real PostgreSQL database, see {@code EncryptedTextMigrationIT}. */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TextCipher.class, EncryptedTextConverter.class, GoogleRefreshTokenStore.class})
@EnabledIfSystemProperty(named = "postgres.url", matches = "jdbc:postgresql:.+")
class GoogleRefreshTokenStoreIT {

    private static final String SUBJECT = "refresh-token-it";

    @Autowired
    private GoogleRefreshTokenStore store;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TransactionTemplate transaction;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("postgres.url"));
        registry.add("spring.datasource.username", () -> System.getProperty("postgres.user"));
        registry.add("spring.datasource.password", () -> System.getProperty("postgres.password"));
        registry.add("app.encryption.key", () -> "dGVzdC1vbmx5LWtleS0tbm90LWEtcmVhbC1zZWNyZXQ=");
    }

    @AfterEach
    void removeToken() {
        jdbcTemplate.update("delete from google_refresh_token where google_subject = ?", SUBJECT);
    }

    @Test
    void theTokenIsUnreadableInTheDatabaseAndANewOneReplacesIt() {
        store.save(SUBJECT, "first-token");
        store.save(SUBJECT, "second-token");

        assertThat(jdbcTemplate.queryForList(
                "select token from google_refresh_token where google_subject = ?", String.class, SUBJECT))
                .singleElement().asString().startsWith("enc:v1:").doesNotContain("token");
        assertThat(store.find(SUBJECT)).contains("second-token");
    }

    @Test
    void aRefusedTokenIsForgottenAlthoughTheChangeAroundItIsRolledBack() {
        store.save(SUBJECT, "refused-token");

        transaction.executeWithoutResult(change -> {
            store.delete(SUBJECT, "refused-token");
            change.setRollbackOnly();
        });

        assertThat(store.find(SUBJECT)).isEmpty();
    }

    @Test
    void aTokenSavedByANewerLoginIsNotRemoved() {
        store.save(SUBJECT, "newer-token");

        store.delete(SUBJECT, "refused-token");

        assertThat(store.find(SUBJECT)).contains("newer-token");
    }

    @Test
    void requestsThatFindTheSameTokenRefusedCanAllRemoveIt() throws Exception {
        store.save(SUBJECT, "refused-token");

        try (ExecutorService requests = Executors.newFixedThreadPool(8)) {
            List<Callable<Void>> removals = Collections.nCopies(8, () -> {
                store.delete(SUBJECT, "refused-token");
                return null;
            });
            for (Future<Void> removal : requests.invokeAll(removals)) {
                removal.get(); // Throws if the removal failed.
            }
        }

        assertThat(store.find(SUBJECT)).isEmpty();
    }
}
