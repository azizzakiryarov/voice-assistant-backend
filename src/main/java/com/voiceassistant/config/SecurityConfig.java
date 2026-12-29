package com.voiceassistant.config;

import com.voiceassistant.integration.google.login.GoogleAuthorizationRequestResolver;
import com.voiceassistant.integration.google.login.GoogleLoginSuccessHandler;
import com.voiceassistant.service.AppUserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import java.time.Duration;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Value("${app.frontend-url:/}")
    private String frontendUrl;

    @Value("${app.session-timeout:7d}")
    private Duration sessionTimeout;

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientService authorizedClientService) throws Exception {
        http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/voice-assistent/auth/me").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll()
                )
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository())
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
                )
                .cors(cors -> { })
                // Never used after login, and it would create a session for every visitor without a login.
                .requestCache(cache -> cache.disable())
                .oauth2Login(oauth -> oauth
                        .authorizationEndpoint(endpoint -> endpoint
                                .authorizationRequestResolver(new GoogleAuthorizationRequestResolver(registrations)))
                        .successHandler(new GoogleLoginSuccessHandler(
                                authorizedClientService, frontendUrl, sessionTimeout))
                        .failureUrl(frontendUrl)
                )
                .logout(logout -> logout
                        .logoutSuccessUrl(frontendUrl)
                        .deleteCookies("JSESSIONID")
                );

        return http.build();
    }

    private CookieCsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
        return repository;
    }

    @Bean
    public OAuth2UserService<OidcUserRequest, OidcUser> oidcUserService(AppUserService appUserService) {
        OidcUserService delegate = new OidcUserService();
        return request -> {
            OidcUser oidcUser = delegate.loadUser(request);
            appUserService.createOrUpdate(oidcUser);
            return oidcUser;
        };
    }
}
