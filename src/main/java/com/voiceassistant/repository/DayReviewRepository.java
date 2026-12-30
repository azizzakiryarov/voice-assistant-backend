package com.voiceassistant.repository;

import com.voiceassistant.model.DayReview;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface DayReviewRepository extends JpaRepository<DayReview, Long> {
    Optional<DayReview> findByOwnerIdAndDay(Long ownerId, LocalDate day);
}
