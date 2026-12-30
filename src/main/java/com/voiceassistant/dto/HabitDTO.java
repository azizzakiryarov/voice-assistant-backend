package com.voiceassistant.dto;

import java.time.LocalDate;
import java.util.List;

/** A habit and the days it was kept, among the days that were asked for. */
public record HabitDTO(Long id, String name, List<LocalDate> doneDays) {

    /** Leaves out the name, so that it never ends up in a log. */
    @Override
    public String toString() {
        return "HabitDTO[id=" + id + "]";
    }
}
