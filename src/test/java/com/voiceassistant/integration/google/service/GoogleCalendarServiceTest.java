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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleCalendarServiceTest {

    private final List<String> requests = new ArrayList<>();
    private final List<String> bodies = new ArrayList<>();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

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

    private GoogleCalendarService service(String calendarList) {
        MockHttpTransport transport = new MockHttpTransport() {
            @Override
            public LowLevelHttpRequest buildRequest(String method, String url) {
                requests.add(method + " " + url);
                return new MockLowLevelHttpRequest(url) {
                    @Override
                    public MockLowLevelHttpResponse execute() throws IOException {
                        bodies.add(getContentAsString());
                        return new MockLowLevelHttpResponse()
                                .setContentType("application/json")
                                .setContent(url.contains("/calendarList") ? calendarList : "{\"id\":\"evt-1\"}");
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
            OAuth2AuthorizedClientService clients = mock(OAuth2AuthorizedClientService.class);
            when(clients.loadAuthorizedClient("google", "user-1")).thenReturn(authorizedClient());
            signIn();
            return new GoogleCalendarService(config, clients, "Jobb - blockerad tid");
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void signIn() {
        DefaultOAuth2User user = new DefaultOAuth2User(
                AuthorityUtils.createAuthorityList("ROLE_USER"), Map.of("sub", "user-1"), "sub");
        SecurityContextHolder.getContext().setAuthentication(
                new OAuth2AuthenticationToken(user, user.getAuthorities(), "google"));
    }

    private static OAuth2AuthorizedClient authorizedClient() {
        ClientRegistration registration = ClientRegistration.withRegistrationId("google")
                .clientId("client")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/callback")
                .authorizationUri("http://localhost/auth")
                .tokenUri("http://localhost/token")
                .build();
        OAuth2AccessToken token = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "token", Instant.now(), Instant.now().plusSeconds(3600));
        return new OAuth2AuthorizedClient(registration, "user-1", token);
    }
}
