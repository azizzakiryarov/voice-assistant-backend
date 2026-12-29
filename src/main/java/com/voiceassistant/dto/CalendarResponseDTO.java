package com.voiceassistant.dto;

import com.voiceassistant.model.ItemArea;

import java.time.LocalDateTime;
import java.util.List;

/**
 * The user's Google calendars and what is in them.
 *
 * @param unavailable names of calendars that could not be read this time
 */
public record CalendarResponseDTO(List<CalendarDTO> calendars, List<EventDTO> events, List<String> unavailable) {

    /** @param color the background colour chosen in Google Calendar, such as #9fe1e7 */
    public record CalendarDTO(String id, String name, String color) {
    }

    /**
     * @param calendarId null for a work meeting that is saved only in the planner
     * @param title      null when Google does not show the user more than that the time is busy
     * @param end        exclusive, so an event for the whole of 4 March ends on 5 March at 00:00
     */
    public record EventDTO(
            String calendarId, String title, LocalDateTime start, LocalDateTime end, boolean allDay, ItemArea area) {
    }
}
