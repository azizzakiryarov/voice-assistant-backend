package com.voiceassistant.integration.google.login;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Where the browser is sent during a login. */
class GoogleLoginRedirectTest {

    private static final String FRONTEND = "https://planner.example.com/";

    private final ClientRegistration registration = GoogleLoginFixtures.registration("https://oauth.example.com/token");
    private final GoogleAuthorizationRequestResolver resolver =
            new GoogleAuthorizationRequestResolver(new InMemoryClientRegistrationRepository(registration));
    private final OAuth2AuthorizedClientService clients = mock(OAuth2AuthorizedClientService.class);
    private final GoogleLoginSuccessHandler successHandler = new GoogleLoginSuccessHandler(clients, FRONTEND, Duration.ofDays(7));
    private final MockHttpSession session = new MockHttpSession();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anOrdinaryLoginAsksForALastingLoginWithoutTheApprovalPage() {
        OAuth2AuthorizationRequest toGoogle = resolver.resolve(loginRequest(null));

        assertThat(toGoogle.getAuthorizationRequestUri())
                .startsWith("https://accounts.example.com/auth?")
                .contains("access_type=offline", "state=")
                .doesNotContain("prompt=");
    }

    @Test
    void otherAddressesAreNotLogins() {
        assertThat(resolver.resolve(new MockHttpServletRequest("GET", "/api/voice-assistent/todos"))).isNull();
    }

    @Test
    void aLoginWithARefreshTokenGoesToTheApp() throws Exception {
        logInWith("lasting");

        assertThat(redirectAfterLogin()).isEqualTo(FRONTEND);
        assertThat(session.getMaxInactiveInterval()).isEqualTo(7 * 24 * 60 * 60);
    }

    @Test
    void aLoginWithoutARefreshTokenIsSentToTheApprovalPageOnlyOnce() throws Exception {
        logInWith(null);

        String redirect = redirectAfterLogin();
        assertThat(redirect).isEqualTo("/oauth2/authorization/google?approve=true");

        SecurityContextHolder.getContext().setAuthentication(GoogleLoginFixtures.login());
        assertThat(resolver.resolve(loginRequest("true")).getAuthorizationRequestUri())
                .contains("access_type=offline", "prompt=consent", "login_hint=" + GoogleLoginFixtures.SUBJECT);

        assertThat(redirectAfterLogin()).isEqualTo(FRONTEND);

        // The same browser logs in again another day, when Google has refused the saved token.
        assertThat(redirectAfterLogin()).isEqualTo(redirect);
    }

    private MockHttpServletRequest loginRequest(String approve) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        request.setServletPath("/oauth2/authorization/google");
        request.setSession(session);
        if (approve != null) {
            request.setParameter("approve", approve);
        }
        return request;
    }

    private void logInWith(String refreshToken) {
        when(clients.loadAuthorizedClient("google", GoogleLoginFixtures.SUBJECT)).thenReturn(
                GoogleLoginFixtures.client(registration, Instant.now().plusSeconds(3600), refreshToken));
    }

    private String redirectAfterLogin() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login/oauth2/code/google");
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();
        successHandler.onAuthenticationSuccess(request, response, GoogleLoginFixtures.login());
        return response.getRedirectedUrl();
    }
}
