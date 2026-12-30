package com.voiceassistant.dto;

import jakarta.validation.constraints.Size;

/** What the user wrote before and after a week. Null: not answered. */
public record WeekReviewDTO(
        @Size(max = MAX_LENGTH, message = TOO_LONG) String intention,
        @Size(max = MAX_LENGTH, message = TOO_LONG) String wins,
        @Size(max = MAX_LENGTH, message = TOO_LONG) String lessons
) {
    private static final int MAX_LENGTH = 2000;
    private static final String TOO_LONG = "Texten får vara högst 2000 tecken";

    /** Leaves out the answers, so that they never end up in a log. */
    @Override
    public String toString() {
        return "WeekReviewDTO";
    }
}
