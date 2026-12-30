package com.voiceassistant.repository;

import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.model.WeekReview;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against a real PostgreSQL database, see {@code EncryptedTextMigrationIT}. Every test is rolled back. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TextCipher.class, EncryptedTextConverter.class})
@EnabledIfSystemProperty(named = "postgres.url", matches = "jdbc:postgresql:.+")
class WeekPlanIT {

    private static final LocalDate MONDAY = LocalDate.of(2027, 3, 15);

    @Autowired
    private WeekReviewRepository reviews;
    @Autowired
    private TodoRepository todos;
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
        user.setGoogleSubject("week-plan-it");
        user.setEmail("week-plan-it@example.com");
        database.persist(user);
    }

    @Test
    void everyAnswerIsEncryptedInTheDatabaseAndReadableInTheApp() {
        WeekReview review = new WeekReview(user, MONDAY);
        review.setIntention("Lugn vecka");
        review.setWins("Offerten blev klar");
        review.setLessons("Börja tidigare");
        reviews.saveAndFlush(review);
        database.clear();

        assertThat(jdbcTemplate.queryForMap("select intention, wins, lessons from week_review where id = ?",
                review.getId()).values()).allSatisfy(stored -> assertThat((String) stored).startsWith("enc:v1:"));
        assertThat(reviews.findByOwnerIdAndMonday(user.getId(), MONDAY)).hasValueSatisfying(saved ->
                assertThat(List.of(saved.getIntention(), saved.getWins(), saved.getLessons()))
                        .containsExactly("Lugn vecka", "Offerten blev klar", "Börja tidigare"));
        assertThat(reviews.findByOwnerIdAndMonday(user.getId() + 1, MONDAY)).isEmpty();
    }

    @Test
    void aWeekHasOneReview() {
        reviews.saveAndFlush(new WeekReview(user, MONDAY));

        assertThatThrownBy(() -> reviews.saveAndFlush(new WeekReview(user, MONDAY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsTheTodosChosenForAWeek() {
        TodoItem chosen = todo(MONDAY);
        todo(MONDAY.plusWeeks(1));
        todo(null);
        database.flush();
        database.clear();

        assertThat(todos.findAllByOwnerIdAndChosenWeek(user.getId(), MONDAY))
                .singleElement().satisfies(found -> {
                    assertThat(found.getId()).isEqualTo(chosen.getId());
                    assertThat(found.getWeekPriority()).isEqualTo(1);
                });
    }

    private TodoItem todo(LocalDate week) {
        TodoItem todo = new TodoItem();
        todo.setOwner(user);
        if (week != null) {
            todo.chooseForWeek(week, 1);
        }
        return database.persist(todo);
    }
}
