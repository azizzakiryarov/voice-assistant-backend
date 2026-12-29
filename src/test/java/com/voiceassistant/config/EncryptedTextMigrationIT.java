package com.voiceassistant.config;

import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.Meeting;
import com.voiceassistant.model.Participants;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.AppUserRepository;
import com.voiceassistant.repository.MeetingRepository;
import com.voiceassistant.repository.TodoRepository;
import com.voiceassistant.security.EncryptedTextConverter;
import com.voiceassistant.security.TextCipher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs against a real, empty PostgreSQL database:
 * {@code ./mvnw test -Dtest=EncryptedTextMigrationIT -Dpostgres.url=... -Dpostgres.user=... -Dpostgres.password=...}
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TextCipher.class, EncryptedTextConverter.class, EncryptedTextMigration.class})
@EnabledIfSystemProperty(named = "postgres.url", matches = "jdbc:postgresql:.+")
class EncryptedTextMigrationIT {

    private static final String OTHER_KEY = "b3RoZXItdGVzdC1rZXktbm90LWEtcmVhbC1zZWNyZXQ=";

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private EncryptedTextMigration migration;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private TodoRepository todoRepository;
    @Autowired
    private MeetingRepository meetingRepository;
    @Autowired
    private AppUserRepository appUserRepository;

    private AppUser owner;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("postgres.url"));
        registry.add("spring.datasource.username", () -> System.getProperty("postgres.user"));
        registry.add("spring.datasource.password", () -> System.getProperty("postgres.password"));
        registry.add("app.encryption.key", () -> "dGVzdC1vbmx5LWtleS0tbm90LWEtcmVhbC1zZWNyZXQ=");
    }

    @BeforeEach
    void setUp() {
        AppUser user = new AppUser();
        user.setGoogleSubject("migration-it");
        user.setEmail("test@example.com");
        owner = appUserRepository.saveAndFlush(user);
    }

    @Test
    void savedTextIsUnreadableInTheDatabaseButReadableInTheApp() {
        Meeting meeting = new Meeting();
        meeting.setTitle("Lönesamtal ".repeat(40));
        meeting.setStartTimestamp(LocalDateTime.of(2027, 1, 11, 10, 0));
        meeting.setEndTimestamp(LocalDateTime.of(2027, 1, 11, 11, 0));
        meeting.setParticipants(List.of(new Participants(null, "anna@example.com", "Anna")));
        meeting.setOwner(owner);
        Long id = meetingRepository.saveAndFlush(meeting).getId();

        assertThat(storedText("select title from meeting where id = ?", id)).startsWith("enc:v1:");
        assertThat(storedText("select email from participants where id = ?", meeting.getParticipants().get(0).getId()))
                .startsWith("enc:v1:");
        assertThat(meetingRepository.findAllByOwnerId(owner.getId())).singleElement()
                .extracting(Meeting::getTitle).isEqualTo("Lönesamtal ".repeat(40));
    }

    @Test
    void firstStartEncryptsAllExistingTextOnce() {
        jdbcTemplate.update("delete from encryption_state");
        Long id = insertReadableTodo("Ring läkaren");
        Long looksEncrypted = insertReadableTodo("enc:v1:hej");

        migration.afterPropertiesSet();
        String afterFirstStart = storedDescription(id);
        migration.afterPropertiesSet();

        assertThat(afterFirstStart).startsWith("enc:v1:").doesNotContain("Ring");
        assertThat(storedDescription(id)).isEqualTo(afterFirstStart);
        assertThat(descriptionInTheApp(id)).isEqualTo("Ring läkaren");
        assertThat(descriptionInTheApp(looksEncrypted)).isEqualTo("enc:v1:hej");
    }

    @Test
    void laterStartEncryptsTextSavedByAnOlderVersion() {
        Long id = insertReadableTodo("Köp mjölk");

        migration.afterPropertiesSet();

        assertThat(storedDescription(id)).startsWith("enc:v1:");
        assertThat(descriptionInTheApp(id)).isEqualTo("Köp mjölk");
    }

    @Test
    void wrongKeyStopsTheStartBeforeAnyTextIsChanged() {
        Long id = insertReadableTodo("Köp mjölk");
        EncryptedTextMigration wrongKey =
                new EncryptedTextMigration(jdbcTemplate, transaction, new TextCipher(OTHER_KEY));

        assertThatThrownBy(wrongKey::afterPropertiesSet).isInstanceOf(IllegalStateException.class);
        assertThat(storedDescription(id)).isEqualTo("Köp mjölk");
    }

    private Long insertReadableTodo(String description) {
        return jdbcTemplate.queryForObject(
                "insert into todo_item (description, completed, owner_id) values (?, false, ?) returning id",
                Long.class, description, owner.getId());
    }

    private String storedDescription(Long id) {
        return storedText("select description from todo_item where id = ?", id);
    }

    private String descriptionInTheApp(Long id) {
        return todoRepository.findByIdAndOwnerId(id, owner.getId()).map(TodoItem::getDescription).orElseThrow();
    }

    private String storedText(String sql, Long id) {
        return jdbcTemplate.queryForObject(sql, String.class, id);
    }
}
