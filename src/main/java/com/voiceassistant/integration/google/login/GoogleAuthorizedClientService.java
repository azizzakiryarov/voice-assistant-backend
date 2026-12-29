package com.voiceassistant.integration.google.login;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;

import java.util.Objects;

/**
 * Keeps access tokens in memory and refresh tokens in the database. Google sends a refresh token only when
 * the user approves the app, so later logins and restarts have to reuse the one that was saved then.
 */
public class GoogleAuthorizedClientService implements OAuth2AuthorizedClientService {

    private final OAuth2AuthorizedClientService memory;
    private final GoogleRefreshTokenStore refreshTokens;

    public GoogleAuthorizedClientService(OAuth2AuthorizedClientService memory, GoogleRefreshTokenStore refreshTokens) {
        this.memory = memory;
        this.refreshTokens = refreshTokens;
    }

    @Override
    public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String registrationId, String principalName) {
        return memory.loadAuthorizedClient(registrationId, principalName);
    }

    @Override
    public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal) {
        String googleSubject = principal.getName();
        String saved = refreshTokens.find(googleSubject).orElse(null);
        if (client.getRefreshToken() == null) {
            memory.saveAuthorizedClient(saved == null ? client : withRefreshToken(client, saved), principal);
            return;
        }
        String received = client.getRefreshToken().getTokenValue();
        if (!received.equals(saved)) {
            refreshTokens.save(googleSubject, received);
        }
        memory.saveAuthorizedClient(client, principal);
    }

    @Override
    public void removeAuthorizedClient(String registrationId, String principalName) {
        OAuth2AuthorizedClient client = memory.loadAuthorizedClient(registrationId, principalName);
        if (client != null) {
            forget(client);
        }
    }

    /** Removes this login only. The user can have logged in again, on another device, since it was read. */
    public void forget(OAuth2AuthorizedClient client) {
        String registrationId = client.getClientRegistration().getRegistrationId();
        String googleSubject = client.getPrincipalName();
        OAuth2AuthorizedClient current = memory.loadAuthorizedClient(registrationId, googleSubject);
        if (current != null && Objects.equals(refreshTokenOf(current), refreshTokenOf(client))) {
            memory.removeAuthorizedClient(registrationId, googleSubject);
        }
        if (client.getRefreshToken() != null) {
            refreshTokens.delete(googleSubject, refreshTokenOf(client));
        }
    }

    private static String refreshTokenOf(OAuth2AuthorizedClient client) {
        return client.getRefreshToken() == null ? null : client.getRefreshToken().getTokenValue();
    }

    private static OAuth2AuthorizedClient withRefreshToken(OAuth2AuthorizedClient client, String refreshToken) {
        return new OAuth2AuthorizedClient(
                client.getClientRegistration(),
                client.getPrincipalName(),
                client.getAccessToken(),
                new OAuth2RefreshToken(refreshToken, null));
    }
}
