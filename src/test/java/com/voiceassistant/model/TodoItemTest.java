package com.voiceassistant.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class TodoItemTest {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 4);

    @Test
    void priorityIsKeptOnTheSameDayAndClearedWhenTheTodoMoves() {
        TodoItem todo = new TodoItem();
        todo.setDueDate(DAY);
        todo.setPriority(1);

        todo.setDueDate(LocalDate.of(2027, 3, 4));
        assertThat(todo.getPriority()).isEqualTo(1);

        todo.setDueDate(DAY.plusDays(1));
        assertThat(todo.getPriority()).isNull();
    }
}
