package com.voiceassistant.service;

import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.dto.WeekReviewDTO;
import com.voiceassistant.mapper.Mapper;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.model.WeekReview;
import com.voiceassistant.repository.TodoRepository;
import com.voiceassistant.repository.WeekReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class WeekPlanService {

    private static final WeekReviewDTO NOTHING_ANSWERED = new WeekReviewDTO(null, null, null);

    private final WeekReviewRepository weekReviewRepository;
    private final TodoRepository todoRepository;
    private final AppUserService appUserService;

    @Transactional(readOnly = true)
    public WeekReviewDTO find(LocalDate monday) {
        requireMonday(monday);
        return weekReviewRepository.findByOwnerIdAndMonday(appUserService.getCurrentUser().getId(), monday)
                .map(WeekPlanService::toDto)
                .orElse(NOTHING_ANSWERED);
    }

    /** Replaces all answers for the week. The user is locked, so that two tabs don't create the same week. */
    @Transactional
    public WeekReviewDTO save(LocalDate monday, WeekReviewDTO answers) {
        requireMonday(monday);
        AppUser user = appUserService.lockCurrentUser();
        WeekReview review = weekReviewRepository.findByOwnerIdAndMonday(user.getId(), monday)
                .orElseGet(() -> new WeekReview(user, monday));
        review.setIntention(textOrNull(answers.intention()));
        review.setWins(textOrNull(answers.wins()));
        review.setLessons(textOrNull(answers.lessons()));
        return toDto(weekReviewRepository.save(review));
    }

    /**
     * Replaces the week's choice. A todo belongs to one week at a time, so choosing it for the next week is how
     * it comes along. Its date is not changed, and nothing is sent to Google.
     */
    @Transactional
    public List<TodoItemResponseDTO> choosePriorities(LocalDate monday, List<Long> todoIds) {
        requireMonday(monday);
        Long ownerId = appUserService.lockCurrentUser().getId();
        List<TodoItem> chosen = TodoChoice.load(todoRepository, todoIds, ownerId);

        List<TodoItem> previous = todoRepository.findAllByOwnerIdAndChosenWeek(ownerId, monday);
        previous.forEach(todo -> todo.chooseForWeek(null, null));
        for (int i = 0; i < chosen.size(); i++) {
            chosen.get(i).chooseForWeek(monday, i + 1);
        }
        todoRepository.saveAll(previous);
        todoRepository.saveAll(chosen);
        return chosen.stream().map(Mapper::toTodoResponse).toList();
    }

    private static void requireMonday(LocalDate day) {
        if (day.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new IllegalArgumentException("Veckan anges med sin måndag");
        }
    }

    private static String textOrNull(String text) {
        return StringUtils.hasText(text) ? text.strip() : null;
    }

    private static WeekReviewDTO toDto(WeekReview review) {
        return new WeekReviewDTO(review.getIntention(), review.getWins(), review.getLessons());
    }
}
