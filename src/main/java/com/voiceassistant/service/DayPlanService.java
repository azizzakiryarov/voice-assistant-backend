package com.voiceassistant.service;

import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.exception.GoogleSyncException;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.integration.google.service.GoogleTasksService;
import com.voiceassistant.mapper.Mapper;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.TodoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DayPlanService {

    static final int MAX_PRIORITIES = 5;

    private final TodoRepository todoRepository;
    private final AppUserService appUserService;
    private final GoogleTasksService googleTasksService;

    /**
     * Replaces the day's choice. Chosen todos move to the day if they were on another one. Todos that are
     * no longer chosen stay on the day without a priority. If Google keeps an old date nothing is changed,
     * because the next import would move the todo back.
     */
    @Transactional
    public List<TodoItemResponseDTO> choosePriorities(LocalDate day, List<Long> todoIds) {
        if (todoIds.size() > MAX_PRIORITIES) {
            throw new IllegalArgumentException("Välj högst " + MAX_PRIORITIES + " uppgifter för en dag");
        }
        if (new HashSet<>(todoIds).size() != todoIds.size()) {
            throw new IllegalArgumentException("Samma uppgift är vald flera gånger");
        }

        Long ownerId = appUserService.lockCurrentUser().getId();
        List<TodoItem> chosen = todoIds.stream()
                .map(id -> todoRepository.findByIdAndOwnerId(id, ownerId)
                        .orElseThrow(() -> new ResourceNotFoundException(
                                TodoItemServiceImpl.TODO_ITEM_NOT_FOUND_WITH_ID + id)))
                .toList();
        List<TodoItem> moved = chosen.stream().filter(todo -> !day.equals(todo.getDueDate())).toList();

        List<TodoItem> previous = todoRepository.findAllByOwnerIdAndDueDateAndPriorityIsNotNull(ownerId, day);
        previous.forEach(todo -> todo.setPriority(null));
        for (int i = 0; i < chosen.size(); i++) {
            chosen.get(i).setDueDate(day);
            chosen.get(i).setPriority(i + 1);
        }
        todoRepository.saveAll(previous);
        todoRepository.saveAll(chosen);
        todoRepository.flush(); // Database errors must show up before Google is changed.

        for (TodoItem todo : moved) {
            if (!googleTasksService.moveTaskIfLinked(todo)) {
                throw new GoogleSyncException("Uppgiften kunde inte flyttas i Google Tasks, så valet är inte sparat. "
                        + "Logga in med Google igen och försök en gång till.");
            }
        }
        return chosen.stream().map(Mapper::toTodoResponse).toList();
    }
}
