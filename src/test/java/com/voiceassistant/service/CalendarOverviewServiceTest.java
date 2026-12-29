package com.voiceassistant.service;

import com.google.api.client.googleapis.json.GoogleJsonError;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.http.HttpHeaders;
import com.google.api.client.http.HttpResponseException;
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
        when(google.isWorkCalendar(WORK)).thenReturn(true);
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
        Event trip = allDay("Sportlov", "2027-03-04", "2027-03-06");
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
        Meeting meeting = inGoogle("block-1", workMeeting("Lönesamtal med Anna", DAY.atTime(9, 0), DAY.atTime(10, 0)));
        when(meetings.findAllByOwnerIdAndAreaAndGoogleEventIdIn(eq(5L), eq(ItemArea.WORK), argThat(has("block-1"))))
                .thenReturn(List.of(meeting));

        assertThat(service.read(DAY, DAY).events()).containsExactly(
                new EventDTO("work", "Lönesamtal med Anna", DAY.atTime(9, 0), DAY.atTime(10, 0), false, ItemArea.WORK),
                new EventDTO("work", "Upptagen", DAY.atTime(11, 0), DAY.atTime(12, 0), false, null));
    }

    @Test
    void aWorkMeetingThatNeverReachedGoogleIsStillShown() throws IOException {
        googleHas(new CalendarContents(WORK, List.of()));
        plannerHas(
                workMeeting("Budget", DAY.atTime(13, 0), DAY.atTime(14, 0)),
                workMeeting("Konferens", DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay()));

        assertThat(service.read(DAY, DAY).events()).containsExactly(
                new EventDTO(null, "Konferens", DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay(), true, ItemArea.WORK),
                new EventDTO(null, "Budget", DAY.atTime(13, 0), DAY.atTime(14, 0), false, ItemArea.WORK));
    }

    @Test
    void aWorkMeetingFromBeforeTheEventIdWasSavedIsShownOnce() throws IOException {
        googleHas(new CalendarContents(WORK, List.of(
                event("old-block", "Upptagen", "2027-03-04T09:00:00+01:00", "2027-03-04T10:00:00+01:00"),
                event("other", "Upptagen", "2027-03-04T09:00:00+01:00", "2027-03-04T10:00:00+01:00"))));
        plannerHas(workMeeting("Lönesamtal med Anna", DAY.atTime(9, 0), DAY.atTime(10, 0)));

        assertThat(service.read(DAY, DAY).events()).extracting(EventDTO::title)
                .containsExactly("Lönesamtal med Anna", "Upptagen");
    }

    @Test
    void aWorkMeetingIsShownWhereGoogleHasItNow() throws IOException {
        googleHas(new CalendarContents(WORK, List.of()));
        plannerHas(inGoogle("moved-or-removed", workMeeting("Budget", DAY.atTime(13, 0), DAY.atTime(14, 0))));

        assertThat(service.read(DAY, DAY).events()).isEmpty();
    }

    @Test
    void workMeetingsAreShownFromThePlannerWhenTheWorkCalendarCannotBeRead() throws IOException {
        plannerHas(inGoogle("block-1", workMeeting("Budget", DAY.atTime(13, 0), DAY.atTime(14, 0))));

        googleHas(new CalendarContents(FAMILY, List.of()), new CalendarContents(WORK, null));
        assertThat(service.read(DAY, DAY).events()).extracting(EventDTO::title).containsExactly("Budget");

        googleHas(new CalendarContents(FAMILY, List.of()));
        assertThat(service.read(DAY, DAY).events()).extracting(EventDTO::title).containsExactly("Budget");
    }

    @Test
    void onlyEventsInTheChosenDaysAreShown() throws IOException {
        googleHas(new CalendarContents(FAMILY, List.of(
                allDay("dagen före", "2027-03-03", "2027-03-04"),
                allDay("hela dagen", "2027-03-04", "2027-03-05"),
                allDay("dagen efter", "2027-03-05", "2027-03-06"),
                event("p", "påminnelse vid midnatt", "2027-03-04T00:00:00+01:00", "2027-03-04T00:00:00+01:00"))));

        assertThat(service.read(DAY, DAY).events()).extracting(EventDTO::title)
                .containsExactly("hela dagen", "påminnelse vid midnatt");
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

    @ParameterizedTest
    @CsvSource({
            "401,authError,inte ansluten",
            "403,insufficientPermissions,inte ansluten",
            "403,rateLimitExceeded,svarar inte"})
    void onlyMissingAccessAsksTheUserToLogInAgain(int status, String reason, String message) throws IOException {
        GoogleJsonError details = new GoogleJsonError();
        GoogleJsonError.ErrorInfo info = new GoogleJsonError.ErrorInfo();
        info.setReason(reason);
        details.setErrors(List.of(info));
        when(google.readCalendars(any(), any())).thenThrow(new GoogleJsonResponseException(
                new HttpResponseException.Builder(status, reason, new HttpHeaders()), details));

        assertThatThrownBy(() -> service.read(DAY, DAY))
                .isInstanceOf(GoogleSyncException.class).hasMessageContaining(message);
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

    private void plannerHas(Meeting... saved) {
        when(meetings.findAllBetween(5L, ItemArea.WORK, DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay()))
                .thenReturn(List.of(saved));
    }

    private static Meeting inGoogle(String eventId, Meeting meeting) {
        meeting.setGoogleEventId(eventId);
        return meeting;
    }

    private static Event allDay(String title, String firstDay, String dayAfter) {
        return new Event().setId(title).setSummary(title)
                .setStart(new EventDateTime().setDate(new DateTime(firstDay)))
                .setEnd(new EventDateTime().setDate(new DateTime(dayAfter)));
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
