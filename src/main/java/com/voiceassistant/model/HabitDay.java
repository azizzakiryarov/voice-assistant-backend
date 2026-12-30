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

import java.time.LocalDate;

/** A day when the user kept a habit. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"habit_id", "day"}))
@Getter
@NoArgsConstructor
public class HabitDay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Habit habit;

    @Column(nullable = false)
    private LocalDate day;

    public HabitDay(Habit habit, LocalDate day) {
        this.habit = habit;
        this.day = day;
    }
}
