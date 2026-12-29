package com.voiceassistant.integration.google.service;

import com.google.api.client.util.DateTime;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.model.CalendarList;
import com.google.api.services.calendar.model.CalendarListEntry;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.Events;
import com.voiceassistant.exception.WorkCalendarNotFoundException;
import com.voiceassistant.integration.google.config.GoogleCalendarConfig;
import com.voiceassistant.mapper.Mapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
public class GoogleCalendarService {

    private final GoogleCalendarConfig googleCalendarConfig;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final String workCalendarName;

    public GoogleCalendarService(
            GoogleCalendarConfig googleCalendarConfig,
            OAuth2AuthorizedClientService authorizedClientService,
            @Value("${app.google.work-calendar-name:Jobb - blockerad tid}") String workCalendarName) {
        this.googleCalendarConfig = googleCalendarConfig;
        this.authorizedClientService = authorizedClientService;
        this.workCalendarName = workCalendarName;
    }

    public List<Event> getUpcomingEvents(int maxResults) throws IOException {
        Calendar calendarService = currentUserCalendarClient();
        DateTime now = new DateTime(System.currentTimeMillis());
        Events events = calendarService.events().list("primary")
                .setMaxResults(maxResults)
                .setTimeMin(now)
                .setOrderBy("startTime")
                .setSingleEvents(true)
                .execute();
        return events.getItems();
    }

    public void createEvent(Event event) throws IOException {
        Calendar calendarService = currentUserCalendarClient();
        // Google sends no invitation unless asked, so guests would only see the event if they
        // looked for it. "all" emails every guest; an event without guests sends nothing.
        Event executed = calendarService.events().insert("primary", event)
                .setSendUpdates("all")
                .execute();
        // Titles and links can contain personal data, so only the id is logged.
        log.info("Google Calendar event created id={}", executed.getId());
    }

    /**
     * Shows the time as busy in the user's work calendar. The parameters are the only thing Google
     * gets to know, so there is no way to pass a title, a place or guests by mistake.
     */
    public void createWorkBlock(LocalDateTime start, LocalDateTime end, boolean allDay) throws IOException {
        Calendar calendarService = currentUserCalendarClient();
        String calendarId = findWorkCalendarId(calendarService);
        Event created = calendarService.events()
                .insert(calendarId, Mapper.busyEvent(start, end, allDay))
                .setSendUpdates("none")
                .execute();
        log.info("Google Calendar work block created id={}", created.getId());
    }

    private String findWorkCalendarId(Calendar calendarService) throws IOException {
        String pageToken = null;
        do {
            CalendarList page = calendarService.calendarList().list()
                    .setMinAccessRole("writer")
                    .setShowHidden(true)
                    .setPageToken(pageToken)
                    .execute();
            List<CalendarListEntry> calendars = page.getItems() == null ? List.of() : page.getItems();
            for (CalendarListEntry calendar : calendars) {
                if (isWorkCalendar(calendar.getSummary()) || isWorkCalendar(calendar.getSummaryOverride())) {
                    return calendar.getId();
                }
            }
            pageToken = page.getNextPageToken();
        } while (pageToken != null);
        throw new WorkCalendarNotFoundException(workCalendarName);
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
        return currentAuthorizedClient() != null;
    }

    private Calendar currentUserCalendarClient() throws IOException {
        OAuth2AuthorizedClient authorizedClient = currentAuthorizedClient();
        if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
            throw new IOException("Google Calendar is not connected for current user");
        }
        try {
            return googleCalendarConfig.calendarClient(authorizedClient.getAccessToken().getTokenValue());
        } catch (GeneralSecurityException e) {
            throw new IOException("Could not create Google Calendar client", e);
        }
    }

    private OAuth2AuthorizedClient currentAuthorizedClient() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof OAuth2AuthenticationToken oauthToken)) {
            return null;
        }
        return authorizedClientService.loadAuthorizedClient(
                oauthToken.getAuthorizedClientRegistrationId(),
                oauthToken.getName());
    }
}
