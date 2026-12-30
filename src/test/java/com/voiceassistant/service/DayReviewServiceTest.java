package com.voiceassistant.service;

import com.voiceassistant.dto.DayReviewDTO;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.DayReview;
import com.voiceassistant.repository.DayReviewRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DayReviewServiceTest {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 4);

    private final DayReviewRepository reviews = mock(DayReviewRepository.class);
    private final AppUserService users = mock(AppUserService.class);
    private final DayReviewService service = new DayReviewService(reviews, users);
    private final AppUser user = new AppUser();

    @BeforeEach
    void setUp() {
        user.setId(5L);
        when(users.getCurrentUser()).thenReturn(user);
        when(users.lockCurrentUser()).thenReturn(user);
        when(reviews.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void aDayWithoutAnswersIsEmpty() {
        when(reviews.findByOwnerIdAndDay(5L, DAY)).thenReturn(Optional.empty());

        assertThat(service.find(DAY)).isEqualTo(new DayReviewDTO(null, null, null, null, null));
    }

    @Test
    void savesTheAnswersForTheSignedInUser() {
        when(reviews.findByOwnerIdAndDay(5L, DAY)).thenReturn(Optional.empty());

        assertThat(service.save(DAY, new DayReviewDTO(" Solen", "Lugn ", 4, null, "  Mötet gick bra \n")))
                .isEqualTo(new DayReviewDTO("Solen", "Lugn", 4, null, "Mötet gick bra"));

        verify(reviews).save(argThat(
                review -> review.getOwner() == user && review.getDay().equals(DAY)));
    }

    @Test
    void newAnswersReplaceTheEarlierOnes() {
        DayReview earlier = new DayReview(user, DAY);
        earlier.setGratitude("Något");
        earlier.setIntention("Lugn");
        earlier.setScore(2);
        earlier.setMood(3);
        earlier.setMemory("Något");
        when(reviews.findByOwnerIdAndDay(5L, DAY)).thenReturn(Optional.of(earlier));

        assertThat(service.save(DAY, new DayReviewDTO("", "Lugn", 5, 3, " ")))
                .isEqualTo(new DayReviewDTO(null, "Lugn", 5, 3, null));

        verify(reviews).save(same(earlier));
    }

    @Test
    void theAnswersAreNotInTheTextThatALogWouldShow() {
        assertThat(new DayReviewDTO("Hemligt", "Hemligt", 1, 1, "Hemligt").toString())
                .doesNotContain("1", "Hemligt");
    }
}
