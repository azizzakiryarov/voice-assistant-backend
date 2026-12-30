package com.voiceassistant.repository;

import com.voiceassistant.model.WeekReview;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface WeekReviewRepository extends JpaRepository<WeekReview, Long> {
    Optional<WeekReview> findByOwnerIdAndMonday(Long ownerId, LocalDate monday);
}
