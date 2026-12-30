package com.voiceassistant.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/** The todos chosen for a day or a week, the most important one first. */
public record PrioritiesRequestDTO(
        @NotNull(message = "todoIds is required") List<@NotNull(message = "todoIds must not contain null") Long> todoIds
) {
}
