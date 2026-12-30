package com.voiceassistant.dto;

/** @param focusSessions all finished sessions with the todo */
public record FocusSessionCountDTO(Long todoId, int focusSessions) {
}
