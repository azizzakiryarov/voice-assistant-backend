package com.voiceassistant.service;

import com.voiceassistant.dto.TodoItemRequestDTO;
import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.exception.GoogleSyncException;
import com.voiceassistant.integration.google.service.GoogleTasksService;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.TodoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TodoItemServiceImplTest {

    private TodoRepository todoRepository;
    private AppUserService appUserService;
    private GoogleTasksService googleTasksService;
    private TodoItemServiceImpl todoItemService;
    private AppUser currentUser;

    @BeforeEach
    void setUp() {
        todoRepository = mock(TodoRepository.class);
        appUserService = mock(AppUserService.class);
        googleTasksService = mock(GoogleTasksService.class);
        currentUser = new AppUser();
        currentUser.setId(5L);
        currentUser.setGoogleSubject("google-subject");
        currentUser.setEmail("aziz@example.com");
        when(appUserService.getCurrentUser()).thenReturn(currentUser);
        todoItemService = new TodoItemServiceImpl(todoRepository, new ModelMapper(), appUserService, googleTasksService);
    }

    @Test
    void updateTodoItemAllowsCompletedOnlyUpdate() {
        TodoItem existing = new TodoItem();
        existing.setId(7L);
        existing.setDescription("köpa kaffe");
        existing.setDueDate(LocalDate.of(2026, 6, 13));
        existing.setCompleted(false);

        TodoItemRequestDTO request = new TodoItemRequestDTO();
        request.setCompleted(true);

        when(todoRepository.findByIdAndOwnerId(7L, 5L)).thenReturn(Optional.of(existing));
        when(todoRepository.save(existing)).thenReturn(existing);

        TodoItemResponseDTO response = todoItemService.updateTodoItem(7L, request);

        assertThat(response.getDescription()).isEqualTo("köpa kaffe");
        assertThat(response.getDueDate()).isEqualTo(LocalDate.of(2026, 6, 13));
        assertThat(response.isCompleted()).isTrue();
        verify(todoRepository).save(existing);
    }

    @Test
    void createTodoItemCreatesTaskInGoogle() {
        TodoItemRequestDTO request = new TodoItemRequestDTO();
        request.setDescription("köpa kaffe");
        when(todoRepository.save(any(TodoItem.class))).thenAnswer(invocation -> invocation.getArgument(0));

        todoItemService.createTodoItem(request);

        verify(googleTasksService).createTaskIfConnected(any(TodoItem.class));
    }

    @Test
    void updateTodoItemMirrorsChangeToGoogle() {
        TodoItem existing = new TodoItem();
        existing.setId(7L);
        existing.setDescription("köpa kaffe");
        TodoItemRequestDTO request = new TodoItemRequestDTO();
        request.setCompleted(true);
        when(todoRepository.findByIdAndOwnerId(7L, 5L)).thenReturn(Optional.of(existing));
        when(todoRepository.save(existing)).thenReturn(existing);

        todoItemService.updateTodoItem(7L, request);

        verify(googleTasksService).updateTaskIfLinked(existing);
    }

    @Test
    void deleteTodoItemRemovesTaskInGoogle() {
        TodoItem existing = new TodoItem();
        existing.setId(7L);
        when(todoRepository.findByIdAndOwnerId(7L, 5L)).thenReturn(Optional.of(existing));

        todoItemService.deleteTodoItem(7L);

        verify(googleTasksService).deleteTaskIfLinked(existing);
        verify(todoRepository).deleteById(7L);
    }

    @Test
    void changingToWorkRemovesTheTaskFromGoogle() {
        TodoItem existing = linkedTodo();
        when(googleTasksService.deleteTaskIfLinked(existing)).thenReturn(true);

        TodoItemResponseDTO response = todoItemService.updateTodoItem(7L, areaChange(ItemArea.WORK));

        verify(googleTasksService).deleteTaskIfLinked(existing);
        verify(googleTasksService, never()).createTaskIfConnected(any());
        assertThat(response.getArea()).isEqualTo(ItemArea.WORK);
        assertThat(response.getGoogleTaskId()).isNull();
        assertThat(response.getSyncStatus()).isEqualTo("LOCAL");
    }

    @Test
    void itemIsNotShownAsWorkWhileGoogleStillHasIt() {
        TodoItem existing = linkedTodo();
        when(googleTasksService.deleteTaskIfLinked(existing)).thenReturn(false);

        // The exception makes the transaction undo the change of area.
        assertThatThrownBy(() -> todoItemService.updateTodoItem(7L, areaChange(ItemArea.WORK)))
                .isInstanceOf(GoogleSyncException.class);
        assertThat(existing.getGoogleTaskId()).isEqualTo("task-1");
    }

    @Test
    void taskStaysInGoogleWhenTheDatabaseRefusesTheChange() {
        linkedTodo();
        doThrow(new DataIntegrityViolationException("database")).when(todoRepository).flush();

        assertThatThrownBy(() -> todoItemService.updateTodoItem(7L, areaChange(ItemArea.WORK)))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(googleTasksService, never()).deleteTaskIfLinked(any());
    }

    @Test
    void changingToPrivateCreatesTheTaskInGoogle() {
        TodoItem existing = linkedTodo();
        existing.setGoogleTaskId(null);
        existing.setArea(ItemArea.WORK);

        todoItemService.updateTodoItem(7L, areaChange(ItemArea.PRIVATE));

        verify(googleTasksService).createTaskIfConnected(existing);
    }

    @Test
    void updateWithoutAreaKeepsTheItemAsWork() {
        TodoItem existing = linkedTodo();
        existing.setGoogleTaskId(null);
        existing.setArea(ItemArea.WORK);

        assertThat(todoItemService.updateTodoItem(7L, areaChange(null)).getArea()).isEqualTo(ItemArea.WORK);
        verify(googleTasksService, never()).createTaskIfConnected(any());
    }

    private TodoItem linkedTodo() {
        TodoItem todoItem = new TodoItem();
        todoItem.setId(7L);
        todoItem.setDescription("Skriv klart offerten");
        todoItem.setGoogleTaskId("task-1");
        todoItem.setSyncStatus("GOOGLE_TASKS_CREATED");
        when(todoRepository.findByIdAndOwnerId(7L, 5L)).thenReturn(Optional.of(todoItem));
        when(todoRepository.save(todoItem)).thenReturn(todoItem);
        return todoItem;
    }

    private static TodoItemRequestDTO areaChange(ItemArea area) {
        TodoItemRequestDTO request = new TodoItemRequestDTO();
        request.setArea(area);
        return request;
    }
}
