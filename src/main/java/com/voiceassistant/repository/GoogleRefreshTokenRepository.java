package com.voiceassistant.repository;

import com.voiceassistant.model.GoogleRefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface GoogleRefreshTokenRepository extends JpaRepository<GoogleRefreshToken, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select saved from GoogleRefreshToken saved where saved.googleSubject = :googleSubject")
    Optional<GoogleRefreshToken> findForUpdate(@Param("googleSubject") String googleSubject);
}
