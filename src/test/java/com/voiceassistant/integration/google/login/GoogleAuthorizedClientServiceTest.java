package com.voiceassistant.integration.google.login;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;

import java.time.Instant;
import java.util.Optional;

import static com.voiceassistant.integration.google.login.GoogleLoginFixtures.SUBJECT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoogleAuthorizedClientServiceTest {

    private final ClientRegistration registration = GoogleLoginFixtures.registration("https://oauth.example.com/token");
    private final GoogleRefreshTokenStore refreshTokens = mock(GoogleRefreshTokenStore.class);
    private final GoogleAuthorizedClientService service = new GoogleAuthorizedClientService(
            new InMemoryOAuth2AuthorizedClientService(new InMemoryClientRegistrationRepository(registration)),
            refreshTokens);

    @Test
    void theFirstRefreshTokenIsSaved() {
        when(refreshTokens.find(SUBJECT)).thenReturn(Optional.empty());

        logInWith("from-google");

        verify(refreshTokens).save(SUBJECT, "from-google");
        assertThat(refreshTokenInUse()).isEqualTo("from-google");
    }

    @Test
    void aLaterLoginWithoutARefreshTokenUsesTheSavedOne() {
        when(refreshTokens.find(SUBJECT)).thenReturn(Optional.of("saved"));

        logInWith(null);

        verify(refreshTokens, never()).save(any(), any());
        assertThat(refreshTokenInUse()).isEqualTo("saved");
    }

    @Test
    void aNewRefreshTokenReplacesTheSavedOneAndTheSameIsNotSavedAgain() {
        when(refreshTokens.find(SUBJECT)).thenReturn(Optional.of("saved"));

        logInWith("saved");
        verify(refreshTokens, never()).save(any(), any());

        logInWith("newer");
        verify(refreshTokens).save(SUBJECT, "newer");
        assertThat(refreshTokenInUse()).isEqualTo("newer");
    }

    @Test
    void aRemovedLoginIsAlsoRemovedFromTheDatabase() {
        when(refreshTokens.find(SUBJECT)).thenReturn(Optional.empty());
        logInWith("from-google");

        service.removeAuthorizedClient("google", SUBJECT);

        verify(refreshTokens).delete(SUBJECT, "from-google");
        OAuth2AuthorizedClient client = service.loadAuthorizedClient("google", SUBJECT);
        assertThat(client).isNull();
    }

    @Test
    void aNewerLoginIsKeptWhenAnOlderOneIsForgotten() {
        when(refreshTokens.find(SUBJECT)).thenReturn(Optional.empty());
        logInWith("older");
        OAuth2AuthorizedClient older = service.loadAuthorizedClient("google", SUBJECT);
        logInWith("newer");

        service.forget(older);

        verify(refreshTokens).delete(SUBJECT, "older");
        assertThat(refreshTokenInUse()).isEqualTo("newer");
    }

    private void logInWith(String refreshToken) {
        service.saveAuthorizedClient(
                GoogleLoginFixtures.client(registration, Instant.now().plusSeconds(3600), refreshToken),
                GoogleLoginFixtures.login());
    }

    private String refreshTokenInUse() {
        OAuth2AuthorizedClient client = service.loadAuthorizedClient("google", SUBJECT);
        return client.getRefreshToken().getTokenValue();
    }
}
