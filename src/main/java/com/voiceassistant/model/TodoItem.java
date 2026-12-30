package com.voiceassistant.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.voiceassistant.security.EncryptedTextConverter;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Setter;
import org.hibernate.annotations.Formula;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Objects;

@Entity
@Data
public class TodoItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "TEXT")
    private String description;
    private LocalDate dueDate;
    private boolean completed;
    /** Place among the day's chosen todos, where 1 is the most important. Null: not chosen. */
    private Integer priority;
    /** The Monday of the week that the todo is chosen for. Null: not chosen. */
    @Setter(AccessLevel.NONE)
    private LocalDate chosenWeek;
    /** Place among the week's chosen todos, where 1 is the most important. */
    @Setter(AccessLevel.NONE)
    private Integer weekPriority;
    /** How many focus sessions are finished. Counted by the database when the todo is read. */
    @Formula("(select count(*) from focus_session session where session.todo_id = id)")
    @Setter(AccessLevel.NONE)
    private int focusSessions;
    private String googleTaskId;
    private String googleTaskListId;
    private String googlePosition;
    private OffsetDateTime googleUpdatedAt;
    private String syncStatus;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private ItemArea area;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    private AppUser owner;

    /** A priority is a place in one day's list, so it does not follow the todo to another day. */
    public void setDueDate(LocalDate dueDate) {
        if (!Objects.equals(this.dueDate, dueDate)) {
            priority = null;
        }
        this.dueDate = dueDate;
    }

    /** Unlike the day's priority, this follows the todo to another day. */
    public void chooseForWeek(LocalDate monday, Integer place) {
        chosenWeek = monday;
        weekPriority = place;
    }

    /** Items saved before the choice existed are private. */
    public ItemArea getArea() {
        return area == null ? ItemArea.PRIVATE : area;
    }
}
