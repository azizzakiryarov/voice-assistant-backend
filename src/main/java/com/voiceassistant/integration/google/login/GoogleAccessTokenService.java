package com.voiceassistant.integration.google.login;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** The signed-in user's Google access token. It lasts for an hour and is renewed here when it has run out. */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleAccessTokenService {

    // Approving ten suggestions asks for the token at least ten times, and each try can take 20 seconds.
    private static final Duration RETRY_AFTER = Duration.ofSeconds(30);

    private final GoogleAuthorizedClientService authorizedClientService;
    private final OAuth2AuthorizedClientManager authorizedClientManager;
    private final Map<String, FailedRenewal> failedRenewals = new ConcurrentHashMap<>();

    /**
     * Empty when the user has to log in to Google again, or when Google could not be reached to renew the token.
     * Never throws, because what the user is saving in the planner must not depend on Google.
     */
    public Optional<String> currentAccessToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof OAuth2AuthenticationToken login)) {
            return Optional.empty();
        }
        OAuth2AuthorizedClient client = authorizedClientService.loadAuthorizedClient(
                login.getAuthorizedClientRegistrationId(), login.getName());
        if (client == null) {
            return Optional.empty();
        }
        FailedRenewal failed = failedRenewals.get(login.getName());
        if (failed != null && failed.appliesTo(client)) {
            return ifValid(client);
        }
        return renewIfNeeded(client, login);
    }

    private Optional<String> renewIfNeeded(OAuth2AuthorizedClient client, OAuth2AuthenticationToken login) {
        try {
            // Without a refresh token, the manager returns the client as it is.
            OAuth2AuthorizedClient current = authorizedClientManager.authorize(
                    OAuth2AuthorizeRequest.withAuthorizedClient(client).principal(login).build());
            failedRenewals.remove(login.getName());
            return ifValid(current);
        } catch (RuntimeException e) {
            String code = e instanceof OAuth2AuthorizationException refusal ? refusal.getError().getErrorCode() : null;
            log.warn("Google access token was not renewed cause={} code={}", e.getClass().getSimpleName(), code);
            failedRenewals.put(login.getName(),
                    new FailedRenewal(client.getAccessToken().getTokenValue(), Instant.now().plus(RETRY_AFTER)));
            if (OAuth2ErrorCodes.INVALID_GRANT.equals(code)) {
                forget(client);
                return Optional.empty();
            }
            return ifValid(client);
        }
    }

    // Google has refused the refresh token, for example because the user has removed the app's access.
    private void forget(OAuth2AuthorizedClient client) {
        try {
            authorizedClientService.forget(client);
        } catch (RuntimeException e) {
            log.warn("Refused Google refresh token was not removed cause={}", e.getClass().getSimpleName());
        }
    }

    private static Optional<String> ifValid(OAuth2AuthorizedClient client) {
        OAuth2AccessToken token = client.getAccessToken();
        boolean isValid = token.getExpiresAt() == null || token.getExpiresAt().isAfter(Instant.now());
        return isValid ? Optional.of(token.getTokenValue()) : Optional.empty();
    }

    /** Belongs to one access token, so that a new login is used at once. */
    private record FailedRenewal(String accessToken, Instant retryAt) {
        boolean appliesTo(OAuth2AuthorizedClient client) {
            return accessToken.equals(client.getAccessToken().getTokenValue()) && Instant.now().isBefore(retryAt);
        }
    }
}
