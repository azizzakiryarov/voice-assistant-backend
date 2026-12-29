package com.voiceassistant.service;

import com.voiceassistant.config.AppTimeZone;
import com.voiceassistant.dto.TodoItemRequestDTO;
import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.exception.GoogleSyncException;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.integration.google.service.GoogleTasksService;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.SyncStatus;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.TodoRepository;
import org.modelmapper.ModelMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
public class TodoItemServiceImpl implements TodoItemService {

    public static final String TODO_ITEM_NOT_FOUND_WITH_ID = "TodoItem not found with id: ";
    private final TodoRepository todoRepository;
    private final ModelMapper modelMapper;
    private final AppUserService appUserService;
    private final GoogleTasksService googleTasksService;

    public TodoItemServiceImpl(
            TodoRepository todoRepository,
            ModelMapper modelMapper,
            AppUserService appUserService,
            GoogleTasksService googleTasksService) {
        this.todoRepository = todoRepository;
        this.modelMapper = modelMapper;
        this.appUserService = appUserService;
        this.googleTasksService = googleTasksService;
    }

    @Override
    public TodoItemResponseDTO createTodoItem(TodoItemRequestDTO todoItemRequestDTO) {
        AppUser owner = appUserService.getCurrentUser();
        TodoItem todoItem = modelMapper.map(todoItemRequestDTO, TodoItem.class);
        if (todoItem.getDescription() == null) {
            throw new IllegalArgumentException("Beskrivning krävs för en uppgift");
        }
        if (todoItem.getDueDate() == null) {
            todoItem.setDueDate(LocalDate.now(AppTimeZone.DEFAULT));
        }
        todoItem.setOwner(owner);
        todoItem.setSyncStatus(SyncStatus.LOCAL.name());
        TodoItem savedTodoItem = todoRepository.save(todoItem);
        googleTasksService.createTaskIfConnected(savedTodoItem);
        return modelMapper.map(savedTodoItem, TodoItemResponseDTO.class);
    }

    @Override
    public TodoItemResponseDTO getTodoItemById(Long id) {
        AppUser owner = appUserService.getCurrentUser();
        TodoItem todoItem = todoRepository
                .findByIdAndOwnerId(id, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException(TODO_ITEM_NOT_FOUND_WITH_ID + id));
        return modelMapper.map(todoItem, TodoItemResponseDTO.class);
    }

    @Override
    public List<TodoItemResponseDTO> getAllTodoItems() {
        AppUser owner = appUserService.getCurrentUser();
        return todoRepository.findAllByOwnerIdSortedLikeGoogle(owner.getId())
                .stream()
                .map(todoItem -> modelMapper.map(todoItem, TodoItemResponseDTO.class))
                .toList();
    }

    @Override
    @Transactional
    public TodoItemResponseDTO updateTodoItem(Long id, TodoItemRequestDTO todoItemRequestDTO) {
        AppUser owner = appUserService.getCurrentUser();
        TodoItem existingTodoItem = todoRepository.findByIdAndOwnerId(id, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException(TODO_ITEM_NOT_FOUND_WITH_ID + id));
        if (todoItemRequestDTO.getDescription() != null && !todoItemRequestDTO.getDescription().isBlank()) {
            existingTodoItem.setDescription(todoItemRequestDTO.getDescription());
        }
        if (todoItemRequestDTO.getDueDate() != null) {
            existingTodoItem.setDueDate(todoItemRequestDTO.getDueDate());
        }
        existingTodoItem.setCompleted(todoItemRequestDTO.isCompleted());

        ItemArea previousArea = existingTodoItem.getArea();
        ItemArea area = todoItemRequestDTO.getArea() != null ? todoItemRequestDTO.getArea() : previousArea;
        existingTodoItem.setArea(area);
        TodoItem updatedTodoItem = todoRepository.save(existingTodoItem);
        if (area == ItemArea.WORK) {
            removeFromGoogle(updatedTodoItem);
        } else if (previousArea == ItemArea.WORK) {
            googleTasksService.createTaskIfConnected(updatedTodoItem);
        } else {
            googleTasksService.updateTaskIfLinked(updatedTodoItem);
        }
        return modelMapper.map(updatedTodoItem, TodoItemResponseDTO.class);
    }

    @Override
    public void deleteTodoItem(Long id) {
        AppUser owner = appUserService.getCurrentUser();
        TodoItem todoItem = todoRepository.findByIdAndOwnerId(id, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException(TODO_ITEM_NOT_FOUND_WITH_ID + id));
        googleTasksService.deleteTaskIfLinked(todoItem);
        todoRepository.deleteById(id);
    }

    // The text must be gone from Google before the item is shown as work, so a failure undoes the change.
    private void removeFromGoogle(TodoItem todoItem) {
        if (todoItem.getGoogleTaskId() == null) {
            return;
        }
        // Database errors must show up before the task is deleted. Otherwise the next import would see a
        // task deleted in Google and delete the item here too.
        todoRepository.flush();
        if (!googleTasksService.deleteTaskIfLinked(todoItem)) {
            throw new GoogleSyncException("Uppgiften finns kvar i Google Tasks och är inte ändrad till Jobb. "
                    + "Logga in med Google igen och försök en gång till.");
        }
        todoItem.setGoogleTaskId(null);
        todoItem.setGoogleTaskListId(null);
        todoItem.setGooglePosition(null);
        todoItem.setGoogleUpdatedAt(null);
        todoItem.setSyncStatus(SyncStatus.LOCAL.name());
        todoRepository.save(todoItem);
    }
}
