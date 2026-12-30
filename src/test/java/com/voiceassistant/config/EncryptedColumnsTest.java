package com.voiceassistant.config;

import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.DayReview;
import com.voiceassistant.model.FocusSession;
import com.voiceassistant.model.FormScan;
import com.voiceassistant.model.GoogleRefreshToken;
import com.voiceassistant.model.Habit;
import com.voiceassistant.model.HabitDay;
import com.voiceassistant.model.Meeting;
import com.voiceassistant.model.Participants;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.model.WeekReview;
import com.voiceassistant.security.EncryptedTextConverter;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Fails when someone adds a text column and forgets to decide whether it must be encrypted. */
class EncryptedColumnsTest {

    // Technical values and the Google account used for signing in. None of these hold the user's own text.
    private static final Set<String> READABLE_ON_PURPOSE = Set.of(
            "TodoItem.googleTaskId", "TodoItem.googleTaskListId", "TodoItem.googlePosition", "TodoItem.syncStatus",
            "Meeting.googleEventId",
            "AppUser.googleSubject", "AppUser.email", "AppUser.name", "AppUser.pictureUrl",
            "GoogleRefreshToken.googleSubject");

    // Encrypted from the first row, so there is no readable text to migrate.
    private static final Set<Class<?>> ALWAYS_ENCRYPTED =
            Set.of(GoogleRefreshToken.class, DayReview.class, WeekReview.class, Habit.class);

    private static final List<Class<?>> ENTITIES =
            List.of(TodoItem.class, Meeting.class, Participants.class, FormScan.class, AppUser.class,
                    GoogleRefreshToken.class, FocusSession.class, DayReview.class,
                    WeekReview.class, Habit.class, HabitDay.class);

    @Test
    void everyTextColumnIsEncryptedOrListedAsReadable() {
        List<String> undecided = textFields()
                .filter(field -> !isEncrypted(field))
                .map(field -> field.getDeclaringClass().getSimpleName() + "." + field.getName())
                .filter(name -> !READABLE_ON_PURPOSE.contains(name))
                .toList();

        assertThat(undecided).isEmpty();
    }

    @Test
    void everyEncryptedColumnIsMigrated() {
        List<EncryptedTextMigration.TextColumn> encrypted = textFields()
                .filter(EncryptedColumnsTest::isEncrypted)
                .filter(field -> !ALWAYS_ENCRYPTED.contains(field.getDeclaringClass()))
                .map(field -> new EncryptedTextMigration.TextColumn(
                        snakeCase(field.getDeclaringClass().getSimpleName()), snakeCase(field.getName())))
                .toList();

        assertThat(EncryptedTextMigration.COLUMNS).containsExactlyInAnyOrderElementsOf(encrypted);
    }

    /** The numbers are answers too, and a mood is as private as a text. */
    @Test
    void everyAnswerInADayReviewIsEncrypted() {
        assertThat(Arrays.stream(DayReview.class.getDeclaredFields())
                .filter(field -> !field.isAnnotationPresent(Convert.class))
                .map(Field::getName))
                .containsExactlyInAnyOrder("id", "owner", "day");
    }

    @Test
    void everyEntityIsCheckedHere() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));

        assertThat(scanner.findCandidateComponents("com.voiceassistant"))
                .extracting(candidate -> candidate.getBeanClassName())
                .containsExactlyInAnyOrderElementsOf(ENTITIES.stream().map(Class::getName).toList());
    }

    private static Stream<Field> textFields() {
        return ENTITIES.stream()
                .flatMap(entity -> Arrays.stream(entity.getDeclaredFields()))
                .filter(field -> field.getType() == String.class);
    }

    private static boolean isEncrypted(Field field) {
        Convert convert = field.getAnnotation(Convert.class);
        return convert != null && convert.converter() == EncryptedTextConverter.class;
    }

    private static String snakeCase(String name) {
        return name.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase();
    }
}
