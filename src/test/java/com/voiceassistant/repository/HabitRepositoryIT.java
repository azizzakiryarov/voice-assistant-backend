package com.voiceassistant.repository;

import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.Habit;
import com.voiceassistant.model.HabitDay;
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
@Import({TextCipher.class, EncryptedTextConverter.class})
@EnabledIfSystemProperty(named = "postgres.url", matches = "jdbc:postgresql:.+")
class HabitRepositoryIT {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 15);

    @Autowired
    private HabitRepository habits;
    @Autowired
    private HabitDayRepository days;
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
        user.setGoogleSubject("habit-it");
        user.setEmail("habit-it@example.com");
        database.persist(user);
    }

    @Test
    void theNameIsEncryptedInTheDatabaseAndReadableInTheApp() {
        Habit habit = habits.saveAndFlush(new Habit(user, "Läsa 30 minuter"));
        database.clear();

        assertThat(jdbcTemplate.queryForObject("select name from habit where id = ?", String.class, habit.getId()))
                .startsWith("enc:v1:");
        assertThat(habits.findAllByOwnerIdOrderById(user.getId()))
                .singleElement().extracting(Habit::getName).isEqualTo("Läsa 30 minuter");
        assertThat(habits.findByIdAndOwnerId(habit.getId(), user.getId() + 1)).isEmpty();
    }

    @Test
    void findsTheDaysAskedForAndOnlyTheUsersOwn() {
        AppUser other = new AppUser();
        other.setGoogleSubject("habit-it-other");
        other.setEmail("habit-it-other@example.com");
        database.persist(other);
        Habit own = habits.save(new Habit(user, "Läsa"));
        Habit others = habits.save(new Habit(other, "Promenad"));
        for (int i = 0; i < 3; i++) {
            days.save(new HabitDay(own, DAY.minusDays(i)));
        }
        days.saveAndFlush(new HabitDay(others, DAY));
        database.clear();

        assertThat(days.findAllByHabitOwnerIdAndDayBetweenOrderByDay(user.getId(), DAY.minusDays(1), DAY))
                .extracting(HabitDay::getDay).containsExactly(DAY.minusDays(1), DAY);
    }

    @Test
    void aDayIsSavedOnceForEachHabit() {
        Habit habit = habits.save(new Habit(user, "Läsa"));
        days.saveAndFlush(new HabitDay(habit, DAY));

        assertThatThrownBy(() -> days.saveAndFlush(new HabitDay(habit, DAY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theDaysGoWithTheHabit() {
        Habit habit = habits.save(new Habit(user, "Läsa"));
        HabitDay day = days.saveAndFlush(new HabitDay(habit, DAY));
        database.clear();

        habits.delete(habits.findById(habit.getId()).orElseThrow());
        habits.flush();
        database.clear();

        assertThat(days.findById(day.getId())).isEmpty();
    }
}
