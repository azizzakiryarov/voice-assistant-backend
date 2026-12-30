package com.voiceassistant.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Keeps a request from asking for more days than a page can show. */
final class DayRange {

    private static final int MAX_DAYS = 42; // six weeks, the most that a month needs

    private DayRange() {
    }

    static void check(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new IllegalArgumentException("Välj minst en och högst " + MAX_DAYS + " dagar");
        }
    }
}
