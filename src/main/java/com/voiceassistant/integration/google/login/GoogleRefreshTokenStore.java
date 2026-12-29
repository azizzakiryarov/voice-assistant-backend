package com.voiceassistant.integration.google.login;

import com.voiceassistant.model.GoogleRefreshToken;
import com.voiceassistant.repository.GoogleRefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Changes are saved in a transaction of their own. A token can be refused in the middle of a change
 * that is then rolled back, and the refused token must be forgotten all the same.
 */
@Component
@RequiredArgsConstructor
public class GoogleRefreshTokenStore {

    private final GoogleRefreshTokenRepository repository;

    @Transactional(readOnly = true)
    public Optional<String> find(String googleSubject) {
        return repository.findById(googleSubject).map(GoogleRefreshToken::getToken);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void save(String googleSubject, String token) {
        repository.findForUpdate(googleSubject).ifPresentOrElse(
                saved -> saved.setToken(token),
                () -> repository.save(new GoogleRefreshToken(googleSubject, token)));
    }

    /** Does nothing if the token has been replaced or removed already. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(String googleSubject, String token) {
        repository.findForUpdate(googleSubject)
                .filter(saved -> saved.getToken().equals(token))
                .ifPresent(repository::delete);
    }
}
