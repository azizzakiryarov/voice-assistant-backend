package com.voiceassistant.service;

import com.voiceassistant.dto.HabitDTO;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.Habit;
import com.voiceassistant.model.HabitDay;
import com.voiceassistant.repository.HabitDayRepository;
import com.voiceassistant.repository.HabitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HabitServiceTest {

    private static final long OWNER_ID = 5L;
    private static final LocalDate DAY = LocalDate.of(2027, 3, 15);

    private final HabitRepository habits = mock(HabitRepository.class);
    private final HabitDayRepository days = mock(HabitDayRepository.class);
    private final AppUserService users = mock(AppUserService.class);
    private final HabitService service = new HabitService(habits, days, users);
    private final AppUser user = new AppUser();

    @BeforeEach
    void setUp() {
        user.setId(OWNER_ID);
        when(users.getCurrentUser()).thenReturn(user);
        when(users.lockCurrentUser()).thenReturn(user);
    }

    @Test
    void everyHabitComesWithItsOwnDays() {
        Habit reading = habit(1, "Läsa");
        Habit walk = habit(2, "Promenad");
        when(habits.findAllByOwnerIdOrderById(OWNER_ID)).thenReturn(List.of(reading, walk));
        when(days.findAllByHabitOwnerIdAndDayBetweenOrderByDay(OWNER_ID, DAY.minusDays(6), DAY))
                .thenReturn(List.of(new HabitDay(reading, DAY.minusDays(1)), new HabitDay(reading, DAY)));

        assertThat(service.find(DAY.minusDays(6), DAY)).containsExactly(
                new HabitDTO(1L, "Läsa", List.of(DAY.minusDays(1), DAY)),
                new HabitDTO(2L, "Promenad", List.of()));
    }

    @Test
    void refusesMoreThanSixWeeksOrDaysInTheWrongOrder() {
        assertThatThrownBy(() -> service.find(DAY, DAY.plusDays(42))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.find(DAY, DAY.minusDays(1))).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(habits, days);
    }

    @Test
    void addsAHabitWithoutSpacesAroundItsName() {
        service.add("  Läsa 30 minuter ");

        ArgumentCaptor<Habit> saved = ArgumentCaptor.forClass(Habit.class);
        verify(habits).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Läsa 30 minuter");
        assertThat(saved.getValue().getOwner()).isSameAs(user);
    }

    @Test
    void theSameHabitIsAddedOnce() {
        when(habits.findAllByOwnerIdOrderById(OWNER_ID)).thenReturn(List.of(habit(1, "Läsa")));

        service.add("läsa ");

        verify(habits, never()).save(any());
    }

    @Test
    void refusesMoreThanTenHabits() {
        when(habits.findAllByOwnerIdOrderById(OWNER_ID))
                .thenReturn(IntStream.rangeClosed(1, 10).mapToObj(i -> habit(i, "Vana " + i)).toList());

        assertThatThrownBy(() -> service.add("En till"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("högst 10");
        verify(habits, never()).save(any());
    }

    @Test
    void aDayIsMarkedOnceAndCanBeTakenBack() {
        Habit reading = habit(1, "Läsa");
        when(habits.findByIdAndOwnerId(1L, OWNER_ID)).thenReturn(Optional.of(reading));
        when(days.findByHabitIdAndDay(1L, DAY)).thenReturn(Optional.empty());

        service.setDone(1L, DAY, false);
        verify(days, never()).delete(any());
        service.setDone(1L, DAY, true);
        ArgumentCaptor<HabitDay> saved = ArgumentCaptor.forClass(HabitDay.class);
        verify(days).save(saved.capture());
        assertThat(saved.getValue().getDay()).isEqualTo(DAY);

        when(days.findByHabitIdAndDay(1L, DAY)).thenReturn(Optional.of(saved.getValue()));
        service.setDone(1L, DAY, true);
        verify(days).save(any()); // still only the first time
        service.setDone(1L, DAY, false);
        verify(days).delete(saved.getValue());
    }

    @Test
    void anotherUsersHabitCanNotBeChanged() {
        when(habits.findByIdAndOwnerId(1L, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.setDone(1L, DAY, true)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.remove(1L)).isInstanceOf(ResourceNotFoundException.class);
        verify(habits, never()).delete(any());
        verifyNoInteractions(days);
    }

    private Habit habit(long id, String name) {
        Habit habit = new Habit(user, name);
        ReflectionTestUtils.setField(habit, "id", id);
        return habit;
    }
}
