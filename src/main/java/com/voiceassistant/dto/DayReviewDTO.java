package com.voiceassistant.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** The answers at the end of a day. Null: not answered. */
public record DayReviewDTO(
        @Min(1) @Max(5) Integer score,
        @Min(1) @Max(5) Integer mood,
        @Size(max = 2000, message = "Texten får vara högst 2000 tecken") String memory
) {
    /** Leaves out the answers, so that they never end up in a log. */
    @Override
    public String toString() {
        return "DayReviewDTO";
    }
}
