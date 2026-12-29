package com.voiceassistant.service;

import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.exception.GoogleSyncException;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.integration.google.service.GoogleTasksService;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.TodoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DayPlanServiceTest {

    private static final long OWNER_ID = 5L;
    private static final LocalDate DAY = LocalDate.of(2027, 3, 4);

    private TodoRepository todoRepository;
    private GoogleTasksService googleTasksService;
    private DayPlanService dayPlanService;

    @BeforeEach
    void setUp() {
        todoRepository = mock(TodoRepository.class);
        googleTasksService = mock(GoogleTasksService.class);
        AppUserService appUserService = mock(AppUserService.class);
        AppUser owner = new AppUser();
        owner.setId(OWNER_ID);
        when(appUserService.lockCurrentUser()).thenReturn(owner);
        when(googleTasksService.moveTaskIfLinked(any())).thenReturn(true);
        dayPlanService = new DayPlanService(todoRepository, appUserService, googleTasksService);
    }

    @Test
    void theOrderOfTheChoiceBecomesThePriority() {
        saved(1L, DAY, null);
        saved(2L, DAY, null);

        List<TodoItemResponseDTO> chosen = dayPlanService.choosePriorities(DAY, List.of(2L, 1L));

        assertThat(chosen).extracting(TodoItemResponseDTO::getId).containsExactly(2L, 1L);
        assertThat(chosen).extracting(TodoItemResponseDTO::getPriority).containsExactly(1, 2);
        verify(googleTasksService, never()).moveTaskIfLinked(any());
    }

    @Test
    void aNewChoiceReplacesThePreviousOne() {
        TodoItem kept = saved(1L, DAY, 1);
        TodoItem dropped = saved(2L, DAY, 2);
        when(todoRepository.findAllByOwnerIdAndDueDateAndPriorityIsNotNull(OWNER_ID, DAY))
                .thenReturn(List.of(kept, dropped));
        TodoItem added = saved(3L, DAY, null);

        dayPlanService.choosePriorities(DAY, List.of(3L, 1L));

        assertThat(added.getPriority()).isEqualTo(1);
        assertThat(kept.getPriority()).isEqualTo(2);
        assertThat(dropped.getPriority()).isNull();
        assertThat(dropped.getDueDate()).isEqualTo(DAY);
    }

    @Test
    void anEmptyChoiceClearsTheDay() {
        TodoItem dropped = saved(1L, DAY, 1);
        when(todoRepository.findAllByOwnerIdAndDueDateAndPriorityIsNotNull(OWNER_ID, DAY)).thenReturn(List.of(dropped));

        assertThat(dayPlanService.choosePriorities(DAY, List.of())).isEmpty();

        assertThat(dropped.getPriority()).isNull();
    }

    @Test
    void aTodoFromAnotherDayMovesAndGoogleIsToldAfterItIsSaved() {
        TodoItem overdue = saved(1L, DAY.minusDays(3), 4);
        TodoItem alreadyThere = saved(2L, DAY, null);

        dayPlanService.choosePriorities(DAY, List.of(1L, 2L));

        assertThat(overdue.getDueDate()).isEqualTo(DAY);
        assertThat(overdue.getPriority()).isEqualTo(1);
        InOrder order = inOrder(todoRepository, googleTasksService);
        order.verify(todoRepository).flush();
        order.verify(googleTasksService).moveTaskIfLinked(overdue);
        verify(googleTasksService, never()).moveTaskIfLinked(alreadyThere);
    }

    @Test
    void theChoiceIsNotSavedWhenGoogleKeepsTheOldDate() {
        TodoItem overdue = saved(1L, DAY.minusDays(3), null);
        when(googleTasksService.moveTaskIfLinked(overdue)).thenReturn(false);

        // The exception rolls the transaction back.
        assertThatThrownBy(() -> dayPlanService.choosePriorities(DAY, List.of(1L)))
                .isInstanceOf(GoogleSyncException.class);
    }

    @Test
    void moreThanFiveAreRefusedAndNothingIsChanged() {
        assertThatThrownBy(() -> dayPlanService.choosePriorities(DAY, List.of(1L, 2L, 3L, 4L, 5L, 6L)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Välj högst 5 uppgifter för en dag");

        verifyNoInteractions(todoRepository, googleTasksService);
    }

    @Test
    void theSameTodoTwiceIsRefused() {
        assertThatThrownBy(() -> dayPlanService.choosePriorities(DAY, List.of(1L, 1L)))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(todoRepository, googleTasksService);
    }

    @Test
    void someoneElsesTodoIsNotFoundAndNothingIsChanged() {
        TodoItem own = saved(1L, DAY.minusDays(1), null);
        when(todoRepository.findByIdAndOwnerId(99L, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> dayPlanService.choosePriorities(DAY, List.of(1L, 99L)))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(own.getDueDate()).isEqualTo(DAY.minusDays(1));
        assertThat(own.getPriority()).isNull();
        verifyNoInteractions(googleTasksService);
    }

    private TodoItem saved(Long id, LocalDate dueDate, Integer priority) {
        TodoItem todo = new TodoItem();
        todo.setId(id);
        todo.setDescription("Uppgift " + id);
        todo.setDueDate(dueDate);
        todo.setPriority(priority);
        when(todoRepository.findByIdAndOwnerId(id, OWNER_ID)).thenReturn(Optional.of(todo));
        return todo;
    }
}
