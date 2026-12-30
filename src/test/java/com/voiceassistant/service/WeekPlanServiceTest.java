package com.voiceassistant.service;

import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.dto.WeekReviewDTO;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.model.WeekReview;
import com.voiceassistant.repository.TodoRepository;
import com.voiceassistant.repository.WeekReviewRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WeekPlanServiceTest {

    private static final long OWNER_ID = 5L;
    private static final LocalDate MONDAY = LocalDate.of(2027, 3, 15);
    private static final LocalDate NEXT_MONDAY = MONDAY.plusWeeks(1);

    private final WeekReviewRepository reviews = mock(WeekReviewRepository.class);
    private final TodoRepository todos = mock(TodoRepository.class);
    private final AppUserService users = mock(AppUserService.class);
    private final WeekPlanService service = new WeekPlanService(reviews, todos, users);
    private final AppUser user = new AppUser();

    @BeforeEach
    void setUp() {
        user.setId(OWNER_ID);
        when(users.getCurrentUser()).thenReturn(user);
        when(users.lockCurrentUser()).thenReturn(user);
        when(reviews.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void aWeekWithoutAnswersIsEmpty() {
        when(reviews.findByOwnerIdAndMonday(OWNER_ID, MONDAY)).thenReturn(Optional.empty());

        assertThat(service.find(MONDAY)).isEqualTo(new WeekReviewDTO(null, null, null));
    }

    @Test
    void newAnswersReplaceTheEarlierOnes() {
        WeekReview earlier = new WeekReview(user, MONDAY);
        earlier.setIntention("Något");
        when(reviews.findByOwnerIdAndMonday(OWNER_ID, MONDAY)).thenReturn(Optional.of(earlier));

        assertThat(service.save(MONDAY, new WeekReviewDTO(" ", " Offerten blev klar\n", null)))
                .isEqualTo(new WeekReviewDTO(null, "Offerten blev klar", null));

        verify(reviews).save(earlier);
    }

    @Test
    void aTodoComesAlongToTheNextWeekWithoutANewDate() {
        TodoItem unfinished = saved(1L);
        unfinished.chooseForWeek(MONDAY, 3);
        TodoItem dropped = saved(2L);
        dropped.chooseForWeek(NEXT_MONDAY, 1);
        when(todos.findAllByOwnerIdAndChosenWeek(OWNER_ID, NEXT_MONDAY)).thenReturn(List.of(dropped));

        List<TodoItemResponseDTO> chosen = service.choosePriorities(NEXT_MONDAY, List.of(1L));

        assertThat(chosen).singleElement().satisfies(todo -> {
            assertThat(todo.getChosenWeek()).isEqualTo(NEXT_MONDAY);
            assertThat(todo.getWeekPriority()).isEqualTo(1);
            assertThat(todo.getDueDate()).isEqualTo(MONDAY);
            assertThat(todo.getPriority()).isEqualTo(2);
        });
        assertThat(dropped.getChosenWeek()).isNull();
        assertThat(dropped.getWeekPriority()).isNull();
    }

    @Test
    void theOrderOfTheChoiceCanBeChanged() {
        TodoItem first = saved(1L);
        first.chooseForWeek(MONDAY, 1);
        TodoItem second = saved(2L);
        second.chooseForWeek(MONDAY, 2);
        when(todos.findAllByOwnerIdAndChosenWeek(OWNER_ID, MONDAY)).thenReturn(List.of(first, second));

        service.choosePriorities(MONDAY, List.of(2L, 1L));

        assertThat(second.getWeekPriority()).isEqualTo(1);
        assertThat(first.getWeekPriority()).isEqualTo(2);
    }

    @Test
    void moreThanFiveOrTheSameTwiceOrSomeoneElsesIsRefused() {
        when(todos.findByIdAndOwnerId(9L, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.choosePriorities(MONDAY, List.of(1L, 2L, 3L, 4L, 5L, 6L)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.choosePriorities(MONDAY, List.of(1L, 1L)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.choosePriorities(MONDAY, List.of(9L)))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(todos, never()).saveAll(any());
    }

    @Test
    void aWeekIsNamedByItsMonday() {
        LocalDate tuesday = MONDAY.plusDays(1);

        assertThatThrownBy(() -> service.find(tuesday)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.save(tuesday, new WeekReviewDTO(null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.choosePriorities(tuesday, List.of()))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(reviews, todos);
    }

    private TodoItem saved(long id) {
        TodoItem todo = new TodoItem();
        todo.setId(id);
        todo.setDueDate(MONDAY);
        todo.setPriority(2);
        when(todos.findByIdAndOwnerId(id, OWNER_ID)).thenReturn(Optional.of(todo));
        return todo;
    }
}
