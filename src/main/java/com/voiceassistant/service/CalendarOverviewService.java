package com.voiceassistant.service;

import com.google.api.client.googleapis.json.GoogleJsonResponseException;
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
import com.voiceassistant.mapper.Mapper;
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

    private static final String NOT_CONNECTED =
            "Google Kalender är inte ansluten. Logga ut och logga in med Google igen.";
    private static final int MAX_DAYS = 42; // six weeks, the most that a month needs

    private final GoogleCalendarService googleCalendarService;
    private final MeetingRepository meetingRepository;
    private final AppUserService appUserService;

    public CalendarResponseDTO read(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new IllegalArgumentException("Välj minst en och högst " + MAX_DAYS + " dagar");
        }
        if (!googleCalendarService.hasCurrentUserCalendarToken()) {
            throw new GoogleSyncException(NOT_CONNECTED);
        }

        LocalDateTime start = from.atStartOfDay();
        LocalDateTime until = to.plusDays(1).atStartOfDay();
        List<CalendarContents> contents = readGoogle(start, until);
        List<EventDTO> events = eventsIn(contents, start, until).stream()
                // Google can also give an all-day event from the day before or after, from a calendar in another time zone.
                .filter(event -> event.start().isBefore(until)
                        && (event.end().isAfter(start) || !event.start().isBefore(start)))
                .sorted(Comparator.comparing(EventDTO::start).thenComparing(EventDTO::end, Comparator.reverseOrder()))
                .toList();

        return new CalendarResponseDTO(
                contents.stream().map(content -> toDto(content.calendar())).toList(),
                events,
                contents.stream().filter(content -> content.events() == null)
                        .map(content -> nameOf(content.calendar())).toList());
    }

    private List<CalendarContents> readGoogle(LocalDateTime start, LocalDateTime until) {
        try {
            return googleCalendarService.readCalendars(
                    start.atZone(AppTimeZone.DEFAULT).toInstant(), until.atZone(AppTimeZone.DEFAULT).toInstant());
        } catch (IOException e) {
            log.warn("Google calendars could not be read cause={}", e.getClass().getSimpleName());
            throw new GoogleSyncException(isAccessMissing(e)
                    ? NOT_CONNECTED
                    : "Google Kalender svarar inte just nu. Försök igen om en stund.");
        }
    }

    // For example when the user did not tick the calendar at the Google login.
    private static boolean isAccessMissing(IOException error) {
        if (!(error instanceof GoogleJsonResponseException answer)) {
            return false;
        }
        return answer.getStatusCode() == 401 || answer.getStatusCode() == 403
                && answer.getDetails() != null && answer.getDetails().getErrors() != null
                && answer.getDetails().getErrors().stream()
                        .anyMatch(reason -> "insufficientPermissions".equals(reason.getReason()));
    }

    // Google only knows that the time is busy. The planner knows what the work meeting is about.
    private List<EventDTO> eventsIn(List<CalendarContents> contents, LocalDateTime start, LocalDateTime until) {
        Long ownerId = appUserService.getCurrentUser().getId();
        List<String> eventIds = contents.stream()
                .flatMap(content -> readable(content).stream()).map(Event::getId).toList();
        Map<String, Meeting> meetingsInGoogle = meetingRepository
                .findAllByOwnerIdAndAreaAndGoogleEventIdIn(ownerId, ItemArea.WORK, eventIds).stream()
                .collect(Collectors.toMap(Meeting::getGoogleEventId, meeting -> meeting, (first, second) -> first));
        List<Meeting> onlyInPlanner = new ArrayList<>(
                meetingRepository.findAllBetween(ownerId, ItemArea.WORK, start, until));
        if (isWorkCalendarRead(contents)) {
            // A meeting that was in Google is shown where Google has it now, or not at all if it was removed there.
            onlyInPlanner.removeIf(meeting -> meeting.getGoogleEventId() != null);
        }

        List<EventDTO> events = new ArrayList<>();
        for (CalendarContents content : contents) {
            boolean isWork = googleCalendarService.isWorkCalendar(content.calendar());
            for (Event event : readable(content)) {
                if (isDeclined(event)) {
                    continue;
                }
                Meeting meeting = meetingsInGoogle.get(event.getId());
                if (meeting == null && isWork) {
                    meeting = takeMeetingAtTheSameTime(onlyInPlanner, event);
                }
                events.add(toDto(content.calendar(), event, meeting));
            }
        }
        onlyInPlanner.stream().map(CalendarOverviewService::toDto).forEach(events::add);
        return events;
    }

    private boolean isWorkCalendarRead(List<CalendarContents> contents) {
        return contents.stream().anyMatch(content ->
                content.events() != null && googleCalendarService.isWorkCalendar(content.calendar()));
    }

    // Meetings from before the planner saved the event id can only be recognised by their time.
    private static Meeting takeMeetingAtTheSameTime(List<Meeting> meetings, Event event) {
        if (!Mapper.BUSY_TITLE.equals(event.getSummary())) {
            return null;
        }
        Meeting match = meetings.stream()
                .filter(meeting -> meeting.getStartTimestamp().equals(toLocal(event.getStart()))
                        && meeting.getEndTimestamp().equals(endOf(event)))
                .findFirst().orElse(null);
        meetings.remove(match);
        return match;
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
        return new EventDTO(
                calendar.getId(),
                workMeeting == null ? event.getSummary() : workMeeting.getTitle(),
                toLocal(event.getStart()),
                endOf(event),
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

    private static LocalDateTime endOf(Event event) {
        return toLocal(event.getEnd() == null ? event.getStart() : event.getEnd());
    }

    // A day without a time is the same day everywhere, so it must not be moved between time zones.
    private static LocalDateTime toLocal(EventDateTime time) {
        DateTime day = time.getDate();
        return day != null
                ? LocalDate.parse(day.toStringRfc3339()).atStartOfDay()
                : LocalDateTime.ofInstant(Instant.ofEpochMilli(time.getDateTime().getValue()), AppTimeZone.DEFAULT);
    }
}
