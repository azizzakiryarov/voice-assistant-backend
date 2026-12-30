package com.voiceassistant.service;

import com.voiceassistant.dto.HabitDTO;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.Habit;
import com.voiceassistant.model.HabitDay;
import com.voiceassistant.repository.HabitDayRepository;
import com.voiceassistant.repository.HabitRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

/** The user is locked before every change, so that two tabs or a double click don't save the same thing twice. */
@Service
@RequiredArgsConstructor
public class HabitService {

    private static final int MAX_HABITS = 10;

    private final HabitRepository habitRepository;
    private final HabitDayRepository habitDayRepository;
    private final AppUserService appUserService;

    @Transactional(readOnly = true)
    public List<HabitDTO> find(LocalDate from, LocalDate to) {
        DayRange.check(from, to);
        Long ownerId = appUserService.getCurrentUser().getId();
        Map<Long, List<LocalDate>> doneDays = habitDayRepository
                .findAllByHabitOwnerIdAndDayBetweenOrderByDay(ownerId, from, to).stream()
                .collect(groupingBy(done -> done.getHabit().getId(), mapping(HabitDay::getDay, toList())));
        return habitRepository.findAllByOwnerIdOrderById(ownerId).stream()
                .map(habit -> new HabitDTO(habit.getId(), habit.getName(),
                        doneDays.getOrDefault(habit.getId(), List.of())))
                .toList();
    }

    /** A habit that the user already has is not added again: the app may not have got the answer the first time. */
    @Transactional
    public void add(String name) {
        AppUser user = appUserService.lockCurrentUser();
        String newName = name.strip();
        List<Habit> habits = habitRepository.findAllByOwnerIdOrderById(user.getId());
        if (habits.stream().anyMatch(habit -> habit.getName().equalsIgnoreCase(newName))) {
            return;
        }
        if (habits.size() >= MAX_HABITS) {
            throw new IllegalArgumentException("Du kan ha högst " + MAX_HABITS + " vanor");
        }
        habitRepository.save(new Habit(user, newName));
    }

    /** The days when the habit was kept go with it. */
    @Transactional
    public void remove(Long id) {
        habitRepository.delete(findOwn(id));
    }

    @Transactional
    public void setDone(Long id, LocalDate day, boolean isDone) {
        Habit habit = findOwn(id);
        Optional<HabitDay> saved = habitDayRepository.findByHabitIdAndDay(id, day);
        if (isDone && saved.isEmpty()) {
            habitDayRepository.save(new HabitDay(habit, day));
        } else if (!isDone) {
            saved.ifPresent(habitDayRepository::delete);
        }
    }

    private Habit findOwn(Long id) {
        return habitRepository.findByIdAndOwnerId(id, appUserService.lockCurrentUser().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Vanan finns inte: " + id));
    }
}
