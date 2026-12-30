package com.voiceassistant.repository;

import com.voiceassistant.model.HabitDay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HabitDayRepository extends JpaRepository<HabitDay, Long> {
    List<HabitDay> findAllByHabitOwnerIdAndDayBetweenOrderByDay(Long ownerId, LocalDate from, LocalDate to);

    Optional<HabitDay> findByHabitIdAndDay(Long habitId, LocalDate day);
}
