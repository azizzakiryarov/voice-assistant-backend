package com.voiceassistant.dto;

import com.voiceassistant.model.ItemArea;
import lombok.Data;

import java.time.LocalDate;
import java.time.OffsetDateTime;

@Data
public class TodoItemResponseDTO {
    private Long id;
    private String description;
    private LocalDate dueDate;
    private boolean completed;
    private String googleTaskId;
    private String googleTaskListId;
    private String googlePosition;
    private OffsetDateTime googleUpdatedAt;
    private String syncStatus;
    private ItemArea area;
    /** 1 to 5 for the todos chosen for the day, otherwise null. */
    private Integer priority;
    /** The Monday of the week that the todo is chosen for, and its place from 1 to 5. Otherwise null. */
    private LocalDate chosenWeek;
    private Integer weekPriority;
    private int focusSessions;
}
