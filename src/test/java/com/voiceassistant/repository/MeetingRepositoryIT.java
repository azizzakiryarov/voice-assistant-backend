package com.voiceassistant.repository;

import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.Meeting;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs against a real PostgreSQL database, see {@code EncryptedTextMigrationIT}. Every test is rolled back. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TextCipher.class, EncryptedTextConverter.class})
@EnabledIfSystemProperty(named = "postgres.url", matches = "jdbc:postgresql:.+")
class MeetingRepositoryIT {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 4);

    @Autowired
    private MeetingRepository meetings;
    @Autowired
    private TestEntityManager database;

    private AppUser user;
    private AppUser someoneElse;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getProperty("postgres.url"));
        registry.add("spring.datasource.username", () -> System.getProperty("postgres.user"));
        registry.add("spring.datasource.password", () -> System.getProperty("postgres.password"));
        registry.add("app.encryption.key", () -> "dGVzdC1vbmx5LWtleS0tbm90LWEtcmVhbC1zZWNyZXQ=");
    }

    @BeforeEach
    void setUp() {
        user = database.persist(user("meeting-it-1"));
        someoneElse = database.persist(user("meeting-it-2"));
    }

    @Test
    void findsTheUsersOwnWorkMeetingsThatAreNotInGoogle() {
        LocalDateTime nine = DAY.atTime(9, 0);
        LocalDateTime ten = DAY.atTime(10, 0);
        save(user, ItemArea.WORK, null, "ends at midnight before", DAY.minusDays(1).atTime(22, 0), DAY.atStartOfDay());
        save(user, ItemArea.WORK, null, "passes midnight", DAY.minusDays(1).atTime(22, 0), DAY.atTime(1, 0));
        save(user, ItemArea.WORK, null, "in the day", nine, ten);
        save(user, ItemArea.WORK, null, "next day", DAY.plusDays(1).atStartOfDay(), DAY.plusDays(1).atTime(1, 0));
        save(user, ItemArea.WORK, "block-1", "in Google", nine, ten);
        save(user, ItemArea.PRIVATE, null, "private", nine, ten);
        save(user, null, null, "from before the choice", nine, ten);
        save(someoneElse, ItemArea.WORK, null, "someone else's", nine, ten);

        assertThat(meetings.findSavedOnlyInThePlanner(
                user.getId(), ItemArea.WORK, DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay()))
                .extracting(Meeting::getTitle).containsExactlyInAnyOrder("passes midnight", "in the day");
    }

    @Test
    void neverGivesTheTitleOfSomeoneElsesMeeting() {
        LocalDateTime nine = DAY.atTime(9, 0);
        LocalDateTime ten = DAY.atTime(10, 0);
        save(user, ItemArea.WORK, "block-1", "mine", nine, ten);
        save(someoneElse, ItemArea.WORK, "block-2", "someone else's", nine, ten);

        assertThat(meetings.findAllByOwnerIdAndAreaAndGoogleEventIdIn(
                user.getId(), ItemArea.WORK, List.of("block-1", "block-2")))
                .extracting(Meeting::getTitle).containsExactly("mine");
        assertThat(meetings.findAllByOwnerIdAndAreaAndGoogleEventIdIn(user.getId(), ItemArea.WORK, List.of())).isEmpty();
    }

    private void save(
            AppUser owner, ItemArea area, String googleEventId, String title, LocalDateTime start, LocalDateTime end) {
        Meeting meeting = new Meeting();
        meeting.setOwner(owner);
        meeting.setArea(area);
        meeting.setGoogleEventId(googleEventId);
        meeting.setTitle(title);
        meeting.setStartTimestamp(start);
        meeting.setEndTimestamp(end);
        database.persistAndFlush(meeting);
    }

    private static AppUser user(String subject) {
        AppUser user = new AppUser();
        user.setGoogleSubject(subject);
        user.setEmail(subject + "@example.com");
        return user;
    }
}
