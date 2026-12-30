package com.voiceassistant.service;

import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.TodoRepository;

import java.util.HashSet;
import java.util.List;

/** The rules for choosing the most important todos, the same for a day and a week. */
final class TodoChoice {

    static final int MAX_PRIORITIES = 5;

    private TodoChoice() {
    }

    /** The user's own todos in the order they were chosen. */
    static List<TodoItem> load(TodoRepository todoRepository, List<Long> todoIds, Long ownerId) {
        if (todoIds.size() > MAX_PRIORITIES) {
            throw new IllegalArgumentException("Välj högst " + MAX_PRIORITIES + " uppgifter");
        }
        if (new HashSet<>(todoIds).size() != todoIds.size()) {
            throw new IllegalArgumentException("Samma uppgift är vald flera gånger");
        }
        return todoIds.stream()
                .map(id -> todoRepository.findByIdAndOwnerId(id, ownerId)
                        .orElseThrow(() -> new ResourceNotFoundException(
                                TodoItemServiceImpl.TODO_ITEM_NOT_FOUND_WITH_ID + id)))
                .toList();
    }
}
