package com.voiceassistant.repository;

import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.FocusSession;
import com.voiceassistant.model.TodoItem;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against a real PostgreSQL database, see {@code EncryptedTextMigrationIT}. Every test is rolled back. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TextCipher.class, EncryptedTextConverter.class})
@EnabledIfSystemProperty(named = "postgres.url", matches = "jdbc:postgresql:.+")
class FocusSessionRepositoryIT {

    private static final Instant START = Instant.parse("2027-03-04T08:00:00.123Z");

    @Autowired
    private FocusSessionRepository sessions;
    @Autowired
    private TodoRepository todos;
    @Autowired
    private TestEntityManager database;

    private AppUser user;
    private TodoItem todo;
    private TodoItem other;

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
        user.setGoogleSubject("focus-session-it");
        user.setEmail("focus-session-it@example.com");
        database.persist(user);
        todo = database.persist(todo("Skriv klart offerten"));
        other = database.persist(todo("Ring verkstaden"));
    }

    @Test
    void aTodoKnowsHowManySessionsItHas() {
        sessions.save(new FocusSession(todo, START, 30));
        sessions.saveAndFlush(new FocusSession(todo, START.plusSeconds(3600), 25));
        database.clear();

        assertThat(todos.findAllByOwnerIdSortedLikeGoogle(user.getId()))
                .extracting(TodoItem::getFocusSessions).containsExactly(2, 0);
        assertThat(sessions.countByTodoId(todo.getId())).isEqualTo(2);
        assertThat(sessions.existsByOwnerIdAndStartedAt(user.getId(), START)).isTrue();
    }

    @Test
    void theDatabaseRefusesTheSameSessionTwice() {
        sessions.saveAndFlush(new FocusSession(todo, START, 30));

        assertThatThrownBy(() -> sessions.saveAndFlush(new FocusSession(other, START, 30)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aTodoWithSessionsCanBeDeleted() {
        sessions.saveAndFlush(new FocusSession(todo, START, 30));
        database.clear();

        todos.deleteById(todo.getId());
        todos.flush();

        assertThat(sessions.countByTodoId(todo.getId())).isZero();
    }

    private TodoItem todo(String description) {
        TodoItem item = new TodoItem();
        item.setDescription(description);
        item.setOwner(user);
        return item;
    }
}
