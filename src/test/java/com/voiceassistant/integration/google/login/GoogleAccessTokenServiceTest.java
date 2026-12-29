package com.voiceassistant.integration.google.login;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Uses the real Spring Security classes, against a small server that plays Google's token endpoint. */
class GoogleAccessTokenServiceTest {

    private static final Instant IN_AN_HOUR = Instant.now().plusSeconds(3600);
    private static final Instant A_MINUTE_AGO = Instant.now().minusSeconds(60);

    private final List<String> refreshRequests = new ArrayList<>();
    private final GoogleRefreshTokenStore refreshTokens = mock(GoogleRefreshTokenStore.class);
    private HttpServer google;
    private int status = 200;
    private String answer = "{\"access_token\":\"second\",\"token_type\":\"Bearer\",\"expires_in\":3600}";
    private ClientRegistration registration;
    private GoogleAuthorizedClientService clients;
    private GoogleAccessTokenService service;

    @BeforeEach
    void setUp() throws IOException {
        google = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        google.createContext("/token", exchange -> {
            refreshRequests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        google.start();

        registration = GoogleLoginFixtures.registration(
                "http://localhost:" + google.getAddress().getPort() + "/token");
        InMemoryClientRegistrationRepository registrations = new InMemoryClientRegistrationRepository(registration);
        when(refreshTokens.find(any())).thenReturn(Optional.empty());
        GoogleLoginConfig config = new GoogleLoginConfig();
        clients = config.authorizedClientService(registrations, refreshTokens);
        service = new GoogleAccessTokenService(clients, config.authorizedClientManager(registrations, clients, 5));
        SecurityContextHolder.getContext().setAuthentication(GoogleLoginFixtures.login());
    }

    @AfterEach
    void tearDown() {
        google.stop(0);
        SecurityContextHolder.clearContext();
    }

    @Test
    void aTokenThatIsStillValidIsUsedAsItIs() {
        logIn(IN_AN_HOUR, "lasting");

        assertThat(service.currentAccessToken()).contains("first");
        assertThat(refreshRequests).isEmpty();
    }

    @Test
    void anExpiredTokenIsRenewedOnceAndTheRefreshTokenIsKept() {
        logIn(A_MINUTE_AGO, "lasting");

        assertThat(service.currentAccessToken()).contains("second");
        assertThat(service.currentAccessToken()).contains("second");
        assertThat(refreshRequests).singleElement().asString()
                .contains("grant_type=refresh_token", "refresh_token=lasting");
        assertThat(clients.loadAuthorizedClient("google", GoogleLoginFixtures.SUBJECT).getRefreshToken().getTokenValue())
                .isEqualTo("lasting");
    }

    @Test
    void aRefusedRefreshTokenIsForgotten() {
        logIn(A_MINUTE_AGO, "revoked");
        status = 400;
        answer = "{\"error\":\"invalid_grant\"}";

        assertThat(service.currentAccessToken()).isEmpty();
        verify(refreshTokens).delete(GoogleLoginFixtures.SUBJECT, "revoked");
        assertThat(service.currentAccessToken()).isEmpty();
        assertThat(refreshRequests).hasSize(1);
    }

    @Test
    void whenGoogleIsDownTheRefreshTokenIsKeptAndEveryCallDoesNotWaitForAnotherTry() {
        logIn(A_MINUTE_AGO, "lasting");
        status = 503;
        answer = "";

        assertThat(service.currentAccessToken()).isEmpty();
        assertThat(service.currentAccessToken()).isEmpty();
        assertThat(refreshRequests).hasSize(1);
        verify(refreshTokens, never()).delete(any(), any());

        logIn(IN_AN_HOUR, "lasting", "after-new-login");
        assertThat(service.currentAccessToken()).contains("after-new-login");
    }

    @Test
    void theLastMinuteOfATokenIsUsedWhenItCanNotBeRenewed() {
        logIn(Instant.now().plusSeconds(30), "lasting");
        status = 503;
        answer = "";

        assertThat(service.currentAccessToken()).contains("first");
        assertThat(service.currentAccessToken()).contains("first");
        assertThat(refreshRequests).hasSize(1);
    }

    @Test
    void aDatabaseErrorDoesNotStopWhatTheUserIsDoing() {
        logIn(A_MINUTE_AGO, "revoked");
        status = 400;
        answer = "{\"error\":\"invalid_grant\"}";
        doThrow(new IllegalStateException("database")).when(refreshTokens).delete(any(), any());

        assertThat(service.currentAccessToken()).isEmpty();
    }

    @Test
    void anExpiredTokenIsNotUsedWithoutARefreshToken() {
        logIn(A_MINUTE_AGO, null);

        assertThat(service.currentAccessToken()).isEmpty();
        assertThat(refreshRequests).isEmpty();
    }

    @Test
    void thereIsNoTokenWithoutALogin() {
        assertThat(service.currentAccessToken()).isEmpty();
        SecurityContextHolder.clearContext();
        assertThat(service.currentAccessToken()).isEmpty();
    }

    private void logIn(Instant expiresAt, String refreshToken) {
        logIn(expiresAt, refreshToken, "first");
    }

    private void logIn(Instant expiresAt, String refreshToken, String accessToken) {
        clients.saveAuthorizedClient(
                GoogleLoginFixtures.client(registration, expiresAt, refreshToken, accessToken),
                GoogleLoginFixtures.login());
    }
}
