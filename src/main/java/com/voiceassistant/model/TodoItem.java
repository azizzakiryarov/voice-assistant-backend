package com.voiceassistant.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.voiceassistant.security.EncryptedTextConverter;
import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.OffsetDateTime;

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

    /** Items saved before the choice existed are private. */
    public ItemArea getArea() {
        return area == null ? ItemArea.PRIVATE : area;
    }
}
