package com.voiceassistant.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/** @param minutes the time worked, without pauses */
public record FocusSessionRequestDTO(@NotNull Instant startedAt, @Min(1) @Max(60) int minutes) {
}
