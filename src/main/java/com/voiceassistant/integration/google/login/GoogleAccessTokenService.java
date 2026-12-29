package com.voiceassistant.integration.google.login;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

/** The signed-in user's Google access token. It lasts for an hour and is renewed here when it has run out. */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleAccessTokenService {

    private final OAuth2AuthorizedClientManager authorizedClientManager;

    /** Empty when the user has to log in to Google again, or when Google could not be reached to renew the token. */
    public Optional<String> currentAccessToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof OAuth2AuthenticationToken login)) {
            return Optional.empty();
        }
        try {
            OAuth2AuthorizedClient client = authorizedClientManager.authorize(OAuth2AuthorizeRequest
                    .withClientRegistrationId(login.getAuthorizedClientRegistrationId())
                    .principal(login)
                    .build());
            // Without a refresh token, the manager returns the old access token as it is.
            return Optional.ofNullable(client)
                    .map(OAuth2AuthorizedClient::getAccessToken)
                    .filter(token -> token.getExpiresAt() == null || token.getExpiresAt().isAfter(Instant.now()))
                    .map(token -> token.getTokenValue());
        } catch (OAuth2AuthorizationException e) {
            log.warn("Google access token was not renewed code={}", e.getError().getErrorCode());
            return Optional.empty();
        }
    }
}
