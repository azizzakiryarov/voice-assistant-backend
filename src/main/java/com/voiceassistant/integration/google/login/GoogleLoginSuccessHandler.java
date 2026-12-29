package com.voiceassistant.integration.google.login;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;

import java.io.IOException;
import java.time.Duration;

/**
 * Someone who approved the app before it asked for a lasting login gets no refresh token from Google.
 * They are sent once to Google's approval page. If that gives no token either, the login still works for an hour.
 */
public class GoogleLoginSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final OAuth2AuthorizedClientService authorizedClientService;
    private final Duration sessionTimeout;

    public GoogleLoginSuccessHandler(
            OAuth2AuthorizedClientService authorizedClientService, String frontendUrl, Duration sessionTimeout) {
        super(frontendUrl);
        setAlwaysUseDefaultTargetUrl(true);
        this.authorizedClientService = authorizedClientService;
        this.sessionTimeout = sessionTimeout;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException, ServletException {
        HttpSession session = request.getSession();
        // Only for those who have logged in. Visitors' sessions would otherwise fill the memory.
        session.setMaxInactiveInterval((int) sessionTimeout.toSeconds());
        boolean alreadyAsked = session.getAttribute(GoogleAuthorizationRequestResolver.APPROVAL_ASKED) != null;
        session.removeAttribute(GoogleAuthorizationRequestResolver.APPROVAL_ASKED);
        if (!alreadyAsked && authentication instanceof OAuth2AuthenticationToken login && !isLasting(login)) {
            clearAuthenticationAttributes(request);
            getRedirectStrategy().sendRedirect(request, response, GoogleAuthorizationRequestResolver.BASE_URI
                    + "/" + login.getAuthorizedClientRegistrationId()
                    + "?" + GoogleAuthorizationRequestResolver.APPROVE_PARAMETER + "=true");
            return;
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }

    private boolean isLasting(OAuth2AuthenticationToken login) {
        OAuth2AuthorizedClient client = authorizedClientService.loadAuthorizedClient(
                login.getAuthorizedClientRegistrationId(), login.getName());
        return client != null && client.getRefreshToken() != null;
    }
}
