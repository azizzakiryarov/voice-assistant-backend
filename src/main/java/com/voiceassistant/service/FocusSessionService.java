package com.voiceassistant.service;

import com.voiceassistant.dto.FocusSessionCountDTO;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.model.FocusSession;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.FocusSessionRepository;
import com.voiceassistant.repository.TodoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class FocusSessionService {

    private final FocusSessionRepository focusSessionRepository;
    private final TodoRepository todoRepository;
    private final AppUserService appUserService;

    /**
     * Counts a finished session. The app sends it again when it did not get an answer, or from a second tab,
     * and the same session is then counted once.
     */
    @Transactional
    public FocusSessionCountDTO finish(Long todoId, Instant startedAt, int minutes) {
        Long ownerId = appUserService.lockCurrentUser().getId();
        TodoItem todo = todoRepository.findByIdAndOwnerId(todoId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        TodoItemServiceImpl.TODO_ITEM_NOT_FOUND_WITH_ID + todoId));

        Instant start = startedAt.truncatedTo(ChronoUnit.MILLIS); // what a browser knows, and the database keeps
        if (!focusSessionRepository.existsByOwnerIdAndStartedAt(ownerId, start)) {
            focusSessionRepository.saveAndFlush(new FocusSession(todo, start, minutes));
        }
        return new FocusSessionCountDTO(todoId, focusSessionRepository.countByTodoId(todoId));
    }
}
