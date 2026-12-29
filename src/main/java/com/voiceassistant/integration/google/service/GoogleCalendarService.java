package com.voiceassistant.integration.google.service;

import com.google.api.client.util.DateTime;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.model.CalendarList;
import com.google.api.services.calendar.model.CalendarListEntry;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.Events;
import com.voiceassistant.exception.WorkCalendarNotFoundException;
import com.voiceassistant.integration.google.config.GoogleCalendarConfig;
import com.voiceassistant.integration.google.login.GoogleAccessTokenService;
import com.voiceassistant.mapper.Mapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

@Slf4j
@Service
public class GoogleCalendarService {

    private static final int MAX_EVENTS_PER_PAGE = 2500; // the most that Google allows

    private final GoogleCalendarConfig googleCalendarConfig;
    private final GoogleAccessTokenService accessTokenService;
    private final String workCalendarName;

    public GoogleCalendarService(
            GoogleCalendarConfig googleCalendarConfig,
            GoogleAccessTokenService accessTokenService,
            @Value("${app.google.work-calendar-name:Jobb - blockerad tid}") String workCalendarName) {
        this.googleCalendarConfig = googleCalendarConfig;
        this.accessTokenService = accessTokenService;
        this.workCalendarName = workCalendarName;
    }

    /**
     * Every calendar in the user's list, with its events from one point in time to another. A calendar that can
     * not be read does not stop the others. The work calendar is read even if the user has hidden it in Google.
     */
    public List<CalendarContents> readCalendars(Instant from, Instant until) throws IOException {
        Calendar calendarService = currentUserCalendarClient();
        List<CalendarListEntry> calendars = listCalendars(calendarService, request -> request.setShowHidden(true)).stream()
                .filter(calendar -> !Boolean.TRUE.equals(calendar.getHidden()) || isWorkCalendar(calendar))
                .toList();
        // One request per calendar, at the same time, so that ten calendars take as long as one.
        List<Future<CalendarContents>> answers;
        try (ExecutorService requests = Executors.newVirtualThreadPerTaskExecutor()) {
            answers = calendars.stream()
                    .map(calendar -> requests.submit(() -> readCalendar(calendarService, calendar, from, until)))
                    .toList();
        } // waits until all of them are done
        return answers.stream().map(Future::resultNow).toList();
    }

    private CalendarContents readCalendar(
            Calendar calendarService, CalendarListEntry calendar, Instant from, Instant until) {
        List<Event> events = new ArrayList<>();
        try {
            String pageToken = null;
            do {
                Events page = calendarService.events().list(calendar.getId())
                        .setTimeMin(new DateTime(from.toEpochMilli()))
                        .setTimeMax(new DateTime(until.toEpochMilli()))
                        .setSingleEvents(true)
                        .setMaxResults(MAX_EVENTS_PER_PAGE)
                        // Only what the planner shows. Of the guests, only the user is needed.
                        .setMaxAttendees(1)
                        .setFields("nextPageToken,items(id,summary,start,end,attendees(self,responseStatus))")
                        .setPageToken(pageToken)
                        .execute();
                events.addAll(page.getItems() == null ? List.of() : page.getItems());
                pageToken = page.getNextPageToken();
            } while (pageToken != null);
            return new CalendarContents(calendar, events);
        } catch (IOException | RuntimeException e) {
            // The calendar's name and id can be personal data.
            log.warn("One Google calendar could not be read cause={}", e.getClass().getSimpleName());
            return new CalendarContents(calendar, null);
        }
    }

    /** @return the id of the event in Google Calendar */
    public String createEvent(Event event) throws IOException {
        Calendar calendarService = currentUserCalendarClient();
        // Google sends no invitation unless asked, so guests would only see the event if they
        // looked for it. "all" emails every guest; an event without guests sends nothing.
        Event executed = calendarService.events().insert("primary", event)
                .setSendUpdates("all")
                .execute();
        // Titles and links can contain personal data, so only the id is logged.
        log.info("Google Calendar event created id={}", executed.getId());
        return executed.getId();
    }

    /**
     * Shows the time as busy in the user's work calendar. The parameters are the only thing Google
     * gets to know, so there is no way to pass a title, a place or guests by mistake.
     *
     * @return the id of the event in Google Calendar
     */
    public String createWorkBlock(LocalDateTime start, LocalDateTime end, boolean allDay) throws IOException {
        Calendar calendarService = currentUserCalendarClient();
        String calendarId = findWorkCalendarId(calendarService);
        Event created = calendarService.events()
                .insert(calendarId, Mapper.busyEvent(start, end, allDay))
                .setSendUpdates("none")
                .execute();
        log.info("Google Calendar work block created id={}", created.getId());
        return created.getId();
    }

    private String findWorkCalendarId(Calendar calendarService) throws IOException {
        return listCalendars(calendarService, request -> request.setMinAccessRole("writer").setShowHidden(true)).stream()
                .filter(this::isWorkCalendar)
                .map(CalendarListEntry::getId)
                .findFirst()
                .orElseThrow(() -> new WorkCalendarNotFoundException(workCalendarName));
    }

    private static List<CalendarListEntry> listCalendars(
            Calendar calendarService, Consumer<Calendar.CalendarList.List> choice) throws IOException {
        List<CalendarListEntry> calendars = new ArrayList<>();
        String pageToken = null;
        do {
            Calendar.CalendarList.List request = calendarService.calendarList().list().setPageToken(pageToken);
            choice.accept(request);
            CalendarList page = request.execute();
            calendars.addAll(page.getItems() == null ? List.of() : page.getItems());
            pageToken = page.getNextPageToken();
        } while (pageToken != null);
        return calendars;
    }

    public boolean isWorkCalendar(CalendarListEntry calendar) {
        return isWorkCalendar(calendar.getSummary()) || isWorkCalendar(calendar.getSummaryOverride());
    }

    private boolean isWorkCalendar(String name) {
        return name != null && name.trim().equalsIgnoreCase(workCalendarName);
    }

    public Event updateEvent(String eventId, Event event) throws IOException {
        Calendar calendarService = currentUserCalendarClient();
        return calendarService.events().update("primary", eventId, event).execute();
    }

    public void deleteEvent(String eventId) throws IOException {
        Calendar calendarService = currentUserCalendarClient();
        calendarService.events().delete("primary", eventId).execute();
    }

    public boolean hasCurrentUserCalendarToken() {
        return accessTokenService.currentAccessToken().isPresent();
    }

    private Calendar currentUserCalendarClient() throws IOException {
        String accessToken = accessTokenService.currentAccessToken()
                .orElseThrow(() -> new IOException("Google Calendar is not connected for current user"));
        try {
            return googleCalendarConfig.calendarClient(accessToken);
        } catch (GeneralSecurityException e) {
            throw new IOException("Could not create Google Calendar client", e);
        }
    }
}
