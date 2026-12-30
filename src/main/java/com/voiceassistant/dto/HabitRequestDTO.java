package com.voiceassistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record HabitRequestDTO(
        @NotBlank(message = "Vanan måste ha ett namn")
        @Size(max = 100, message = "Namnet får vara högst 100 tecken") String name
) {
    /** Leaves out the name, so that it never ends up in a log. */
    @Override
    public String toString() {
        return "HabitRequestDTO";
    }
}
