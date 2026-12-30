package com.voiceassistant.repository;

import com.voiceassistant.model.FocusSession;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface FocusSessionRepository extends JpaRepository<FocusSession, Long> {
    boolean existsByOwnerIdAndStartedAt(Long ownerId, Instant startedAt);

    int countByTodoId(Long todoId);
}
