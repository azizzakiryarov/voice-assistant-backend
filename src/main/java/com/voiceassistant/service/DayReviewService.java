package com.voiceassistant.service;

import com.voiceassistant.dto.DayReviewDTO;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.DayReview;
import com.voiceassistant.repository.DayReviewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class DayReviewService {

    private static final DayReviewDTO NOTHING_ANSWERED = new DayReviewDTO(null, null, null, null, null);

    private final DayReviewRepository dayReviewRepository;
    private final AppUserService appUserService;

    @Transactional(readOnly = true)
    public DayReviewDTO find(LocalDate day) {
        return dayReviewRepository.findByOwnerIdAndDay(appUserService.getCurrentUser().getId(), day)
                .map(DayReviewService::toDto)
                .orElse(NOTHING_ANSWERED);
    }

    /** Replaces all answers for the day. The user is locked, so that two tabs don't create the same day. */
    @Transactional
    public DayReviewDTO save(LocalDate day, DayReviewDTO answers) {
        AppUser user = appUserService.lockCurrentUser();
        DayReview review = dayReviewRepository.findByOwnerIdAndDay(user.getId(), day)
                .orElseGet(() -> new DayReview(user, day));
        review.setGratitude(textOrNull(answers.gratitude()));
        review.setIntention(textOrNull(answers.intention()));
        review.setScore(answers.score());
        review.setMood(answers.mood());
        review.setMemory(textOrNull(answers.memory()));
        return toDto(dayReviewRepository.save(review));
    }

    private static String textOrNull(String text) {
        return StringUtils.hasText(text) ? text.strip() : null;
    }

    private static DayReviewDTO toDto(DayReview review) {
        return new DayReviewDTO(review.getGratitude(), review.getIntention(),
                review.getScore(), review.getMood(), review.getMemory());
    }
}
