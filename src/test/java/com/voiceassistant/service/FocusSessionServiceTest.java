package com.voiceassistant.service;

import com.voiceassistant.dto.FocusSessionCountDTO;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.FocusSession;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.FocusSessionRepository;
import com.voiceassistant.repository.TodoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FocusSessionServiceTest {

    private static final Instant START = Instant.parse("2027-03-04T08:00:00.123Z");

    private final FocusSessionRepository sessions = mock(FocusSessionRepository.class);
    private final TodoRepository todos = mock(TodoRepository.class);
    private final AppUserService users = mock(AppUserService.class);
    private final FocusSessionService service = new FocusSessionService(sessions, todos, users);

    private final AppUser user = new AppUser();
    private final TodoItem todo = new TodoItem();

    @BeforeEach
    void setUp() {
        user.setId(5L);
        todo.setId(7L);
        todo.setOwner(user);
        when(users.lockCurrentUser()).thenReturn(user);
        when(todos.findByIdAndOwnerId(7L, 5L)).thenReturn(Optional.of(todo));
    }

    @Test
    void savesTheSessionAndReturnsHowManyThereAre() {
        when(sessions.countByTodoId(7L)).thenReturn(3);

        assertThat(service.finish(7L, START, 30)).isEqualTo(new FocusSessionCountDTO(7L, 3));

        ArgumentCaptor<FocusSession> saved = ArgumentCaptor.forClass(FocusSession.class);
        verify(sessions).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getOwner()).isSameAs(user);
        assertThat(saved.getValue().getTodo()).isSameAs(todo);
        assertThat(saved.getValue().getStartedAt()).isEqualTo(START);
        assertThat(saved.getValue().getMinutes()).isEqualTo(30);
    }

    @Test
    void theSameSessionIsCountedOnce() {
        when(sessions.existsByOwnerIdAndStartedAt(5L, START)).thenReturn(true);
        when(sessions.countByTodoId(7L)).thenReturn(1);

        assertThat(service.finish(7L, START.plusNanos(1), 30).focusSessions()).isEqualTo(1);

        verify(sessions, never()).saveAndFlush(any());
    }

    @Test
    void someoneElsesTodoIsNotFound() {
        when(todos.findByIdAndOwnerId(8L, 5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.finish(8L, START, 30)).isInstanceOf(ResourceNotFoundException.class);

        verify(sessions, never()).saveAndFlush(any());
    }
}
