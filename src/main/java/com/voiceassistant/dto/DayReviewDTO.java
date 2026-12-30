package com.voiceassistant.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** The answers at the start and at the end of a day. Null: not answered. */
public record DayReviewDTO(
        @Size(max = MAX_LENGTH, message = TOO_LONG) String gratitude,
        @Size(max = MAX_LENGTH, message = TOO_LONG) String intention,
        @Min(1) @Max(5) Integer score,
        @Min(1) @Max(5) Integer mood,
        @Size(max = MAX_LENGTH, message = TOO_LONG) String memory
) {
    private static final int MAX_LENGTH = 2000;
    private static final String TOO_LONG = "Texten får vara högst 2000 tecken";

    /** Leaves out the answers, so that they never end up in a log. */
    @Override
    public String toString() {
        return "DayReviewDTO";
    }
}
