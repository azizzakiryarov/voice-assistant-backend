package com.voiceassistant.repository;

import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.DayReview;
import com.voiceassistant.security.EncryptedNumberConverter;
import com.voiceassistant.security.EncryptedTextConverter;
import com.voiceassistant.security.TextCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against a real PostgreSQL database, see {@code EncryptedTextMigrationIT}. Every test is rolled back. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TextCipher.class, EncryptedTextConverter.class, EncryptedNumberConverter.class})
@EnabledIfSystemProperty(named = "postgres.url", matches = "jdbc:postgresql:.+")
class DayReviewRepositoryIT {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 4);

    @Autowired
    private DayReviewRepository reviews;
    @Autowired
    private TestEntityManager database;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AppUser user;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("postgres.url"));
        registry.add("spring.datasource.username", () -> System.getProperty("postgres.user"));
        registry.add("spring.datasource.password", () -> System.getProperty("postgres.password"));
        registry.add("app.encryption.key", () -> "dGVzdC1vbmx5LWtleS0tbm90LWEtcmVhbC1zZWNyZXQ=");
    }

    @BeforeEach
    void setUp() {
        user = new AppUser();
        user.setGoogleSubject("day-review-it");
        user.setEmail("day-review-it@example.com");
        database.persist(user);
    }

    @Test
    void everyAnswerIsEncryptedInTheDatabaseAndReadableInTheApp() {
        DayReview review = new DayReview(user, DAY);
        review.setGratitude("Solen");
        review.setIntention("Lugn");
        review.setScore(4);
        review.setMood(2);
        review.setMemory("Mötet gick bra");
        reviews.saveAndFlush(review);
        database.clear();

        assertThat(jdbcTemplate.queryForMap(
                "select gratitude, intention, score, mood, memory from day_review where id = ?", review.getId())
                .values()).allSatisfy(stored -> assertThat((String) stored).startsWith("enc:v1:"));

        assertThat(reviews.findByOwnerIdAndDay(user.getId(), DAY)).hasValueSatisfying(saved -> {
            assertThat(saved.getGratitude()).isEqualTo("Solen");
            assertThat(saved.getIntention()).isEqualTo("Lugn");
            assertThat(saved.getScore()).isEqualTo(4);
            assertThat(saved.getMood()).isEqualTo(2);
            assertThat(saved.getMemory()).isEqualTo("Mötet gick bra");
        });
        assertThat(reviews.findByOwnerIdAndDay(user.getId(), DAY.plusDays(1))).isEmpty();
        assertThat(reviews.findByOwnerIdAndDay(user.getId() + 1, DAY)).isEmpty();
    }

    @Test
    void anAnswerCanBeLeftOut() {
        Long id = reviews.saveAndFlush(new DayReview(user, DAY)).getId();
        database.clear();

        assertThat(reviews.findById(id)).hasValueSatisfying(saved -> {
            assertThat(saved.getScore()).isNull();
            assertThat(saved.getMemory()).isNull();
        });
    }

    @Test
    void aDayHasOneReview() {
        reviews.saveAndFlush(new DayReview(user, DAY));

        assertThatThrownBy(() -> reviews.saveAndFlush(new DayReview(user, DAY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
