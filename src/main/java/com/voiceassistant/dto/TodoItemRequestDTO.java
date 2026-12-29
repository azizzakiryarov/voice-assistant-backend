package com.voiceassistant.dto;

import com.voiceassistant.model.ItemArea;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import java.time.LocalDate;

@Data
public class TodoItemRequestDTO {
    @NotBlank(message = "description is required")
    private String description;
    private LocalDate dueDate;
    private boolean completed;
    /** Left out: private for a new item, unchanged for an existing one. */
    private ItemArea area;
}
