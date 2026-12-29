package com.voiceassistant.repository;

import com.voiceassistant.model.GoogleRefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoogleRefreshTokenRepository extends JpaRepository<GoogleRefreshToken, String> {
}
