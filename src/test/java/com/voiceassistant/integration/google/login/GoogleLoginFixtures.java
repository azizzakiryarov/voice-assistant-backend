package com.voiceassistant.integration.google.login;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

import java.time.Instant;
import java.util.Map;

final class GoogleLoginFixtures {

    static final String SUBJECT = "user-1";

    private GoogleLoginFixtures() {
    }

    static OAuth2AuthenticationToken login() {
        DefaultOAuth2User user = new DefaultOAuth2User(
                AuthorityUtils.createAuthorityList("ROLE_USER"), Map.of("sub", SUBJECT), "sub");
        return new OAuth2AuthenticationToken(user, user.getAuthorities(), "google");
    }

    static ClientRegistration registration(String tokenUri) {
        return ClientRegistration.withRegistrationId("google")
                .clientId("client")
                .clientSecret("secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("https://accounts.example.com/auth")
                .tokenUri(tokenUri)
                .scope("openid", "tasks")
                .build();
    }

    static OAuth2AuthorizedClient client(ClientRegistration registration, Instant expiresAt, String refreshToken) {
        return client(registration, expiresAt, refreshToken, "first");
    }

    static OAuth2AuthorizedClient client(
            ClientRegistration registration, Instant expiresAt, String refreshToken, String token) {
        OAuth2AccessToken accessToken = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, token, expiresAt.minusSeconds(3600), expiresAt);
        return new OAuth2AuthorizedClient(registration, SUBJECT, accessToken,
                refreshToken == null ? null : new OAuth2RefreshToken(refreshToken, null));
    }
}
