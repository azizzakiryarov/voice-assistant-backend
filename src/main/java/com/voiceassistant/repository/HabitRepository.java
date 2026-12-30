package com.voiceassistant.repository;

import com.voiceassistant.model.Habit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface HabitRepository extends JpaRepository<Habit, Long> {
    List<Habit> findAllByOwnerIdOrderById(Long ownerId);

    Optional<Habit> findByIdAndOwnerId(Long id, Long ownerId);
}
