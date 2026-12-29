package com.voiceassistant.service;

import com.google.api.client.util.DateTime;
import com.google.api.services.calendar.model.CalendarListEntry;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.EventAttendee;
import com.google.api.services.calendar.model.EventDateTime;
import com.voiceassistant.dto.CalendarResponseDTO;
import com.voiceassistant.dto.CalendarResponseDTO.CalendarDTO;
import com.voiceassistant.dto.CalendarResponseDTO.EventDTO;
import com.voiceassistant.exception.GoogleSyncException;
import com.voiceassistant.integration.google.service.CalendarContents;
import com.voiceassistant.integration.google.service.GoogleCalendarService;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.Meeting;
import com.voiceassistant.repository.MeetingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CalendarOverviewServiceTest {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 4);
    private static final CalendarListEntry FAMILY = new CalendarListEntry()
            .setId("family").setSummary("Familj").setBackgroundColor("#9fe1e7");
    private static final CalendarListEntry WORK = new CalendarListEntry()
            .setId("work").setSummary("Jobb - blockerad tid").setBackgroundColor("#f83a22");

    private final GoogleCalendarService google = mock(GoogleCalendarService.class);
    private final MeetingRepository meetings = mock(MeetingRepository.class);
    private final AppUserService users = mock(AppUserService.class);
    private final CalendarOverviewService service = new CalendarOverviewService(google, meetings, users);

    @BeforeEach
    void setUp() {
        AppUser user = new AppUser();
        user.setId(5L);
        when(users.getCurrentUser()).thenReturn(user);
        when(google.hasCurrentUserCalendarToken()).thenReturn(true);
    }

    @Test
    void showsEventsFromAllCalendarsInTheOrderTheyHappen() throws IOException {
        googleHas(
                new CalendarContents(FAMILY, List.of(event("f1", "Fotboll", "2027-03-04T17:00:00+01:00", "2027-03-04T18:00:00+01:00"))),
                new CalendarContents(WORK, List.of(event("w1", "Upptagen", "2027-03-04T09:00:00+01:00", "2027-03-04T10:00:00+01:00"))));

        CalendarResponseDTO calendar = service.read(DAY, DAY);

        assertThat(calendar.calendars()).containsExactly(
                new CalendarDTO("family", "Familj", "#9fe1e7"),
                new CalendarDTO("work", "Jobb - blockerad tid", "#f83a22"));
        assertThat(calendar.events()).containsExactly(
                new EventDTO("work", "Upptagen", DAY.atTime(9, 0), DAY.atTime(10, 0), false, null),
                new EventDTO("family", "Fotboll", DAY.atTime(17, 0), DAY.atTime(18, 0), false, null));
        assertThat(calendar.unavailable()).isEmpty();
    }

    @Test
    void aDayStartsAndEndsAtMidnightInSwedenAlsoWhenTheClockChanges() throws IOException {
        googleHas();

        service.read(LocalDate.of(2027, 3, 28), LocalDate.of(2027, 3, 28));

        verify(google).readCalendars(Instant.parse("2027-03-27T23:00:00Z"), Instant.parse("2027-03-28T22:00:00Z"));
    }

    @Test
    void timesFromOtherTimeZonesBecomeSwedishTime() throws IOException {
        googleHas(new CalendarContents(FAMILY,
                List.of(event("f1", "Samtal", "2027-03-04T08:00:00-05:00", "2027-03-04T09:00:00-05:00"))));

        assertThat(service.read(DAY, DAY).events()).singleElement()
                .extracting(EventDTO::start).isEqualTo(DAY.atTime(14, 0));
    }

    @Test
    void anAllDayEventKeepsItsDaysAndComesFirst() throws IOException {
        Event trip = new Event().setId("f2").setSummary("Sportlov")
                .setStart(new EventDateTime().setDate(new DateTime("2027-03-04")))
                .setEnd(new EventDateTime().setDate(new DateTime("2027-03-06")));
        googleHas(new CalendarContents(FAMILY,
                List.of(event("f1", "Nattbuss", "2027-03-04T00:00:00+01:00", "2027-03-04T01:00:00+01:00"), trip)));

        assertThat(service.read(DAY, DAY).events()).containsExactly(
                new EventDTO("family", "Sportlov", DAY.atStartOfDay(), DAY.plusDays(2).atStartOfDay(), true, null),
                new EventDTO("family", "Nattbuss", DAY.atStartOfDay(), DAY.atTime(1, 0), false, null));
    }

    @Test
    void aWorkBlockShowsWhatThePlannerKnowsAboutIt() throws IOException {
        googleHas(new CalendarContents(WORK, List.of(
                event("block-1", "Upptagen", "2027-03-04T09:00:00+01:00", "2027-03-04T10:00:00+01:00"),
                event("other", "Upptagen", "2027-03-04T11:00:00+01:00", "2027-03-04T12:00:00+01:00"))));
        Meeting meeting = workMeeting("Lönesamtal med Anna", DAY.atTime(9, 0), DAY.atTime(10, 0));
        meeting.setGoogleEventId("block-1");
        when(meetings.findAllByOwnerIdAndAreaAndGoogleEventIdIn(eq(5L), eq(ItemArea.WORK), argThat(has("block-1"))))
                .thenReturn(List.of(meeting));

        assertThat(service.read(DAY, DAY).events()).containsExactly(
                new EventDTO("work", "Lönesamtal med Anna", DAY.atTime(9, 0), DAY.atTime(10, 0), false, ItemArea.WORK),
                new EventDTO("work", "Upptagen", DAY.atTime(11, 0), DAY.atTime(12, 0), false, null));
    }

    @Test
    void aWorkMeetingThatNeverReachedGoogleIsStillShown() throws IOException {
        googleHas(new CalendarContents(FAMILY, List.of()));
        when(meetings.findSavedOnlyInThePlanner(5L, ItemArea.WORK, DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay()))
                .thenReturn(List.of(
                        workMeeting("Budget", DAY.atTime(13, 0), DAY.atTime(14, 0)),
                        workMeeting("Konferens", DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay())));

        assertThat(service.read(DAY, DAY).events()).containsExactly(
                new EventDTO(null, "Konferens", DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay(), true, ItemArea.WORK),
                new EventDTO(null, "Budget", DAY.atTime(13, 0), DAY.atTime(14, 0), false, ItemArea.WORK));
    }

    @Test
    void anInvitationTheUserDeclinedIsNotShown() throws IOException {
        googleHas(new CalendarContents(FAMILY, List.of(
                invitation("no", "declined"), invitation("maybe", "tentative"), invitation("new", "needsAction"))));

        assertThat(service.read(DAY, DAY).events()).extracting(EventDTO::title).containsExactly("maybe", "new");
    }

    @Test
    void aCalendarThatCouldNotBeReadIsNamed() throws IOException {
        googleHas(
                new CalendarContents(FAMILY.clone().setSummaryOverride("Hemma"), null),
                new CalendarContents(WORK, List.of()));

        CalendarResponseDTO calendar = service.read(DAY, DAY);

        assertThat(calendar.unavailable()).containsExactly("Hemma");
        assertThat(calendar.calendars()).hasSize(2);
    }

    @Test
    void googleNotAnsweringIsExplained() throws IOException {
        when(google.readCalendars(any(), any())).thenThrow(new IOException("503"));

        assertThatThrownBy(() -> service.read(DAY, DAY))
                .isInstanceOf(GoogleSyncException.class).hasMessageContaining("svarar inte");
    }

    @Test
    void aMissingConnectionIsExplained() throws IOException {
        when(google.hasCurrentUserCalendarToken()).thenReturn(false);

        assertThatThrownBy(() -> service.read(DAY, DAY))
                .isInstanceOf(GoogleSyncException.class).hasMessageContaining("inte ansluten");
        verify(google, never()).readCalendars(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"2027-03-04,2027-03-03", "2027-03-01,2027-04-12"})
    void tooFewOrTooManyDaysAreRefused(LocalDate from, LocalDate to) {
        assertThatThrownBy(() -> service.read(from, to)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sixWholeWeeksAreAllowed() throws IOException {
        googleHas();

        assertThat(service.read(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 4, 11)).events()).isEmpty();
    }

    private void googleHas(CalendarContents... contents) throws IOException {
        when(google.readCalendars(any(), any())).thenReturn(List.of(contents));
    }

    private static org.mockito.ArgumentMatcher<Collection<String>> has(String id) {
        return ids -> ids != null && ids.contains(id);
    }

    private static Event event(String id, String title, String start, String end) {
        return new Event().setId(id).setSummary(title)
                .setStart(new EventDateTime().setDateTime(new DateTime(start)))
                .setEnd(new EventDateTime().setDateTime(new DateTime(end)));
    }

    private static Event invitation(String title, String answer) {
        return event(title, title, "2027-03-04T09:00:00+01:00", "2027-03-04T10:00:00+01:00")
                .setAttendees(List.of(new EventAttendee().setSelf(true).setResponseStatus(answer)));
    }

    private static Meeting workMeeting(String title, LocalDateTime start, LocalDateTime end) {
        Meeting meeting = new Meeting();
        meeting.setTitle(title);
        meeting.setStartTimestamp(start);
        meeting.setEndTimestamp(end);
        meeting.setArea(ItemArea.WORK);
        return meeting;
    }
}
