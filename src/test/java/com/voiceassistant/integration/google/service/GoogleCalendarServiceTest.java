package com.voiceassistant.integration.google.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.client.http.LowLevelHttpRequest;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpRequest;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.EventAttendee;
import com.voiceassistant.exception.WorkCalendarNotFoundException;
import com.voiceassistant.integration.google.config.GoogleCalendarConfig;
import com.voiceassistant.integration.google.login.GoogleAccessTokenService;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleCalendarServiceTest {

    private static final Instant FROM = Instant.parse("2027-03-03T23:00:00Z");
    private static final Instant UNTIL = Instant.parse("2027-03-04T23:00:00Z");

    // The calendars are read at the same time.
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final List<String> bodies = Collections.synchronizedList(new ArrayList<>());

    @Test
    void createEventAsksGoogleToEmailInvitationsToGuests() throws Exception {
        service("{}").createEvent(new Event()
                .setSummary("Möte med Anna")
                .setAttendees(List.of(new EventAttendee().setEmail("anna@example.com"))));

        assertThat(requests).singleElement().asString()
                .startsWith("POST ")
                .contains("/calendars/primary/events")
                .contains("sendUpdates=all");
    }

    @Test
    void workBlockTellsGoogleOnlyThatTheTimeIsBusy() throws Exception {
        service("""
                {"items":[{"id":"me@example.com","summary":"me@example.com"},{"id":"work-id","summary":"Jobb - blockerad tid"}]}
                """).createWorkBlock(LocalDateTime.of(2027, 1, 11, 10, 0), LocalDateTime.of(2027, 1, 11, 11, 0), false);

        assertThat(requests.get(0)).startsWith("GET ").contains("/users/me/calendarList", "minAccessRole=writer", "showHidden=true");
        assertThat(requests.get(1)).startsWith("POST ").contains("/calendars/work-id/events", "sendUpdates=none");
        JsonNode sent = new ObjectMapper().readTree(bodies.get(1));
        assertThat(sent.fieldNames()).toIterable().containsExactlyInAnyOrder("summary", "start", "end");
        assertThat(sent.path("summary").asText()).isEqualTo("Upptagen");
        assertThat(sent.at("/start/dateTime").asText()).isEqualTo("2027-01-11T09:00:00.000Z");
    }

    @Test
    void allDayWorkBlockUsesDates() throws Exception {
        service("{\"items\":[{\"id\":\"work-id\",\"summary\":\"Jobb - blockerad tid\"}]}")
                .createWorkBlock(LocalDateTime.of(2027, 1, 12, 0, 0), LocalDateTime.of(2027, 1, 13, 0, 0), true);

        JsonNode sent = new ObjectMapper().readTree(bodies.get(1));
        assertThat(sent.at("/start/date").asText()).isEqualTo("2027-01-12");
        assertThat(sent.at("/end/date").asText()).isEqualTo("2027-01-13");
    }

    @Test
    void emptyCalendarListMeansThatTheWorkCalendarIsMissing() {
        GoogleCalendarService service = service("{}");

        assertThatThrownBy(() -> service.createWorkBlock(
                LocalDateTime.of(2027, 1, 11, 10, 0), LocalDateTime.of(2027, 1, 11, 11, 0), false))
                .isInstanceOf(WorkCalendarNotFoundException.class);
    }

    @Test
    void workBlockIsNotCreatedInAnotherCalendar() {
        GoogleCalendarService service = service("{\"items\":[{\"id\":\"me@example.com\",\"summary\":\"me@example.com\"}]}");

        assertThatThrownBy(() -> service.createWorkBlock(
                LocalDateTime.of(2027, 1, 11, 10, 0), LocalDateTime.of(2027, 1, 11, 11, 0), false))
                .isInstanceOf(WorkCalendarNotFoundException.class)
                .hasMessageContaining("Jobb - blockerad tid");
        assertThat(requests).hasSize(1);
    }

    @Test
    void createdEventsReturnTheirIdInGoogle() throws Exception {
        GoogleCalendarService service = service("{\"items\":[{\"id\":\"work-id\",\"summary\":\"Jobb - blockerad tid\"}]}");

        assertThat(service.createEvent(new Event())).isEqualTo("evt-1");
        assertThat(service.createWorkBlock(
                LocalDateTime.of(2027, 1, 11, 10, 0), LocalDateTime.of(2027, 1, 11, 11, 0), false)).isEqualTo("evt-1");
    }

    @Test
    void readsEveryCalendarAndEveryPage() throws Exception {
        List<CalendarContents> contents = service(url -> {
            if (url.contains("/calendarList")) {
                return ok(url.contains("pageToken=list-2")
                        ? "{\"items\":[{\"id\":\"family\",\"summary\":\"Familj\"}]}"
                        : "{\"items\":[{\"id\":\"me\",\"summary\":\"Jag\"}],\"nextPageToken\":\"list-2\"}");
            }
            if (url.contains("/calendars/family/")) {
                return ok("{\"items\":[{\"id\":\"f1\"}]}");
            }
            return ok(url.contains("pageToken=events-2")
                    ? "{\"items\":[{\"id\":\"m2\"}]}"
                    : "{\"items\":[{\"id\":\"m1\"}],\"nextPageToken\":\"events-2\"}");
        }).readCalendars(FROM, UNTIL);

        assertThat(contents).extracting(content -> content.calendar().getId()).containsExactly("me", "family");
        assertThat(contents.get(0).events()).extracting(Event::getId).containsExactly("m1", "m2");
        assertThat(contents.get(1).events()).extracting(Event::getId).containsExactly("f1");
    }

    @Test
    void aHiddenCalendarIsLeftOutUnlessItIsTheWorkCalendar() throws Exception {
        List<CalendarContents> contents = service("""
                {"items":[{"id":"me"},{"id":"old","summary":"Gammal","hidden":true},
                          {"id":"work-id","summary":"Jobb - blockerad tid","hidden":true}]}
                """).readCalendars(FROM, UNTIL);

        assertThat(requests.get(0)).contains("showHidden=true");
        assertThat(contents).extracting(content -> content.calendar().getId()).containsExactly("me", "work-id");
    }

    @Test
    void asksOnlyForTheChosenTimeAndWhatThePlannerShows() throws Exception {
        service("{\"items\":[{\"id\":\"me\"}]}").readCalendars(FROM, UNTIL);

        assertThat(requests).hasSize(2).allSatisfy(request -> assertThat(request).startsWith("GET "));
        assertThat(URLDecoder.decode(requests.get(1), StandardCharsets.UTF_8))
                .contains("timeMin=2027-03-03T23:00:00.000Z", "timeMax=2027-03-04T23:00:00.000Z", "singleEvents=true")
                .contains("fields=nextPageToken,items(id,summary,start,end,attendees(self,responseStatus))");
    }

    @Test
    void oneCalendarThatCannotBeReadDoesNotStopTheOthers() throws Exception {
        List<CalendarContents> contents = service(url -> {
            if (url.contains("/calendarList")) {
                return ok("{\"items\":[{\"id\":\"broken\"},{\"id\":\"me\"}]}");
            }
            return url.contains("/calendars/broken/") ? ok("{}").setStatusCode(404) : ok("{\"items\":[{\"id\":\"m1\"}]}");
        }).readCalendars(FROM, UNTIL);

        assertThat(contents.get(0).events()).isNull();
        assertThat(contents.get(1).events()).hasSize(1);
    }

    @Test
    void aCalendarListThatCannotBeReadIsAnError() {
        GoogleCalendarService service = service(url -> ok("{}").setStatusCode(503));

        assertThatThrownBy(() -> service.readCalendars(FROM, UNTIL)).isInstanceOf(IOException.class);
    }

    private static MockLowLevelHttpResponse ok(String json) {
        return new MockLowLevelHttpResponse().setContentType("application/json").setContent(json);
    }

    private GoogleCalendarService service(String calendarList) {
        return service(url -> ok(url.contains("/calendarList") ? calendarList : "{\"id\":\"evt-1\"}"));
    }

    private GoogleCalendarService service(Function<String, MockLowLevelHttpResponse> google) {
        MockHttpTransport transport = new MockHttpTransport() {
            @Override
            public LowLevelHttpRequest buildRequest(String method, String url) {
                requests.add(method + " " + url);
                return new MockLowLevelHttpRequest(url) {
                    @Override
                    public MockLowLevelHttpResponse execute() throws IOException {
                        bodies.add(getContentAsString());
                        return google.apply(url);
                    }
                };
            }
        };
        Calendar calendar = new Calendar.Builder(transport, GsonFactory.getDefaultInstance(), null)
                .setApplicationName("test")
                .build();
        try {
            GoogleCalendarConfig config = mock(GoogleCalendarConfig.class);
            when(config.calendarClient(anyString())).thenReturn(calendar);
            GoogleAccessTokenService accessTokenService = mock(GoogleAccessTokenService.class);
            when(accessTokenService.currentAccessToken()).thenReturn(Optional.of("token"));
            return new GoogleCalendarService(config, accessTokenService, "Jobb - blockerad tid");
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
