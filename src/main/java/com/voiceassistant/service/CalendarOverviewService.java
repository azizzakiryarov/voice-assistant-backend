package com.voiceassistant.service;

import com.google.api.client.util.DateTime;
import com.google.api.services.calendar.model.CalendarListEntry;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.EventDateTime;
import com.voiceassistant.config.AppTimeZone;
import com.voiceassistant.dto.CalendarResponseDTO;
import com.voiceassistant.dto.CalendarResponseDTO.CalendarDTO;
import com.voiceassistant.dto.CalendarResponseDTO.EventDTO;
import com.voiceassistant.exception.GoogleSyncException;
import com.voiceassistant.integration.google.service.CalendarContents;
import com.voiceassistant.integration.google.service.GoogleCalendarService;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.Meeting;
import com.voiceassistant.repository.MeetingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Everything in the user's calendars. It is read from Google each time, and nothing of it is saved. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CalendarOverviewService {

    private static final int MAX_DAYS = 42; // six weeks, the most that a month needs

    private final GoogleCalendarService googleCalendarService;
    private final MeetingRepository meetingRepository;
    private final AppUserService appUserService;

    public CalendarResponseDTO read(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new IllegalArgumentException("Välj minst en och högst " + MAX_DAYS + " dagar");
        }
        if (!googleCalendarService.hasCurrentUserCalendarToken()) {
            throw new GoogleSyncException("Google Kalender är inte ansluten. Logga ut och logga in med Google igen.");
        }

        List<CalendarContents> contents = readGoogle(from, to);
        Long ownerId = appUserService.getCurrentUser().getId();
        Map<String, Meeting> workMeetings = workMeetingsIn(contents, ownerId);

        List<EventDTO> events = new ArrayList<>();
        for (CalendarContents content : contents) {
            readable(content).stream()
                    .filter(event -> !isDeclined(event))
                    .map(event -> toDto(content.calendar(), event, workMeetings.get(event.getId())))
                    .forEach(events::add);
        }
        meetingRepository.findSavedOnlyInThePlanner(
                        ownerId, ItemArea.WORK, from.atStartOfDay(), to.plusDays(1).atStartOfDay())
                .stream()
                .map(CalendarOverviewService::toDto)
                .forEach(events::add);
        events.sort(Comparator.comparing(EventDTO::start).thenComparing(EventDTO::end, Comparator.reverseOrder()));

        return new CalendarResponseDTO(
                contents.stream().map(content -> toDto(content.calendar())).toList(),
                events,
                contents.stream().filter(content -> content.events() == null)
                        .map(content -> nameOf(content.calendar())).toList());
    }

    private List<CalendarContents> readGoogle(LocalDate from, LocalDate to) {
        try {
            return googleCalendarService.readCalendars(
                    from.atStartOfDay(AppTimeZone.DEFAULT).toInstant(),
                    to.plusDays(1).atStartOfDay(AppTimeZone.DEFAULT).toInstant());
        } catch (IOException e) {
            log.warn("Google calendars could not be read cause={}", e.getClass().getSimpleName());
            throw new GoogleSyncException("Google Kalender svarar inte just nu. Försök igen om en stund.");
        }
    }

    // Google only knows that the time is busy. The planner knows what the meeting is about.
    private Map<String, Meeting> workMeetingsIn(List<CalendarContents> contents, Long ownerId) {
        List<String> eventIds = contents.stream()
                .flatMap(content -> readable(content).stream())
                .map(Event::getId)
                .toList();
        return meetingRepository.findAllByOwnerIdAndAreaAndGoogleEventIdIn(ownerId, ItemArea.WORK, eventIds).stream()
                .collect(Collectors.toMap(Meeting::getGoogleEventId, meeting -> meeting, (first, second) -> first));
    }

    private static List<Event> readable(CalendarContents content) {
        return content.events() == null ? List.of() : content.events();
    }

    private static boolean isDeclined(Event event) {
        return event.getAttendees() != null && event.getAttendees().stream()
                .anyMatch(guest -> Boolean.TRUE.equals(guest.getSelf()) && "declined".equals(guest.getResponseStatus()));
    }

    private static CalendarDTO toDto(CalendarListEntry calendar) {
        return new CalendarDTO(calendar.getId(), nameOf(calendar), calendar.getBackgroundColor());
    }

    private static String nameOf(CalendarListEntry calendar) {
        return calendar.getSummaryOverride() != null ? calendar.getSummaryOverride() : calendar.getSummary();
    }

    private static EventDTO toDto(CalendarListEntry calendar, Event event, Meeting workMeeting) {
        LocalDateTime start = toLocal(event.getStart());
        LocalDateTime end = event.getEnd() == null ? start : toLocal(event.getEnd());
        return new EventDTO(
                calendar.getId(),
                workMeeting == null ? event.getSummary() : workMeeting.getTitle(),
                start,
                end,
                event.getStart().getDate() != null,
                workMeeting == null ? null : ItemArea.WORK);
    }

    private static EventDTO toDto(Meeting meeting) {
        LocalDateTime start = meeting.getStartTimestamp();
        LocalDateTime end = meeting.getEndTimestamp();
        boolean allDay = start.isBefore(end)
                && start.toLocalTime().equals(LocalTime.MIDNIGHT) && end.toLocalTime().equals(LocalTime.MIDNIGHT);
        return new EventDTO(null, meeting.getTitle(), start, end, allDay, ItemArea.WORK);
    }

    // A day without a time is the same day everywhere, so it must not be moved between time zones.
    private static LocalDateTime toLocal(EventDateTime time) {
        DateTime day = time.getDate();
        return day != null
                ? LocalDate.parse(day.toStringRfc3339()).atStartOfDay()
                : LocalDateTime.ofInstant(Instant.ofEpochMilli(time.getDateTime().getValue()), AppTimeZone.DEFAULT);
    }
}
