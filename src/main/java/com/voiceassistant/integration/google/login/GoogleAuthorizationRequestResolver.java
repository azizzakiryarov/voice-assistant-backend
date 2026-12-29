package com.voiceassistant.integration.google.login;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Asks Google for a refresh token, and shows Google's approval page again when {@link GoogleLoginSuccessHandler}
 * needs it. https://developers.google.com/identity/protocols/oauth2/web-server
 */
public class GoogleAuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {

    static final String BASE_URI = "/oauth2/authorization";
    static final String APPROVE_PARAMETER = "approve";
    static final String APPROVAL_ASKED = GoogleAuthorizationRequestResolver.class.getName() + ".APPROVAL_ASKED";

    private final OAuth2AuthorizationRequestResolver delegate;

    public GoogleAuthorizationRequestResolver(ClientRegistrationRepository registrations) {
        this.delegate = new DefaultOAuth2AuthorizationRequestResolver(registrations, BASE_URI);
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return forGoogle(delegate.resolve(request), request);
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
        return forGoogle(delegate.resolve(request, registrationId), request);
    }

    private static OAuth2AuthorizationRequest forGoogle(
            OAuth2AuthorizationRequest authorizationRequest, HttpServletRequest request) {
        if (authorizationRequest == null) {
            return null;
        }
        Consumer<Map<String, Object>> parameters = values -> values.put("access_type", "offline");
        if (request.getParameter(APPROVE_PARAMETER) != null) {
            request.getSession().setAttribute(APPROVAL_ASKED, true);
            parameters = parameters.andThen(values -> values.put("prompt", "consent"));
            Authentication user = SecurityContextHolder.getContext().getAuthentication();
            if (user != null) {
                // The same account again, without choosing it in Google's list.
                parameters = parameters.andThen(values -> values.put("login_hint", user.getName()));
            }
        }
        return OAuth2AuthorizationRequest.from(authorizationRequest).additionalParameters(parameters).build();
    }
}
