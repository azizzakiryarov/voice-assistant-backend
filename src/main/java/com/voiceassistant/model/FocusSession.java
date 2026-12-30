package com.voiceassistant.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/** A finished stretch of work with one todo. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"owner_id", "started_at"}))
@Getter
@NoArgsConstructor
public class FocusSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private AppUser owner;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @OnDelete(action = OnDeleteAction.CASCADE) // in the database, because todos are also deleted by the Google import
    private TodoItem todo;

    /** Also tells sessions apart: nobody starts two at the same moment. */
    @Column(nullable = false)
    private Instant startedAt;

    @Column(nullable = false)
    private int minutes;

    public FocusSession(TodoItem todo, Instant startedAt, int minutes) {
        this.owner = todo.getOwner();
        this.todo = todo;
        this.startedAt = startedAt;
        this.minutes = minutes;
    }
}
