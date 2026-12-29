package com.voiceassistant.integration.google.service;

import com.google.api.services.calendar.model.CalendarListEntry;
import com.google.api.services.calendar.model.Event;

import java.util.List;

/** One of the user's calendars. The events are null when Google did not let the app read them. */
public record CalendarContents(CalendarListEntry calendar, List<Event> events) {
}
