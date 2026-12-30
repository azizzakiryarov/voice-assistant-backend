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

    private static final DayReviewDTO NOTHING_ANSWERED = new DayReviewDTO(null, null, null);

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
        review.setScore(answers.score());
        review.setMood(answers.mood());
        review.setMemory(StringUtils.hasText(answers.memory()) ? answers.memory().strip() : null);
        return toDto(dayReviewRepository.save(review));
    }

    private static DayReviewDTO toDto(DayReview review) {
        return new DayReviewDTO(review.getScore(), review.getMood(), review.getMemory());
    }
}
