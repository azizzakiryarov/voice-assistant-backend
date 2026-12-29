package com.voiceassistant.service;

import com.voiceassistant.dto.MeetingRequestDTO;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.Meeting;
import com.voiceassistant.repository.MeetingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.modelmapper.ModelMapper;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MeetingServiceImplTest {

    private MeetingRepository meetingRepository;
    private MeetingServiceImpl meetingService;

    @BeforeEach
    void setUp() {
        AppUser owner = new AppUser();
        owner.setId(5L);
        AppUserService appUserService = mock(AppUserService.class);
        when(appUserService.getCurrentUser()).thenReturn(owner);
        meetingRepository = mock(MeetingRepository.class);
        when(meetingRepository.save(any(Meeting.class))).thenAnswer(invocation -> invocation.getArgument(0));
        meetingService = new MeetingServiceImpl(meetingRepository, new ModelMapper(), appUserService);
    }

    @Test
    void newMeetingKeepsItsArea() {
        assertThat(meetingService.createMeeting(request(ItemArea.WORK)).getArea()).isEqualTo(ItemArea.WORK);
        assertThat(meetingService.createMeeting(request(null)).getArea()).isEqualTo(ItemArea.PRIVATE);
    }

    @Test
    void updateWithoutAreaKeepsTheMeetingAsWork() {
        when(meetingRepository.findByIdAndOwnerId(7L, 5L)).thenReturn(Optional.of(meeting(ItemArea.WORK)));

        assertThat(meetingService.updateMeeting(7L, request(null)).getArea()).isEqualTo(ItemArea.WORK);
    }

    @Test
    void savedMeetingCannotChangeArea() {
        when(meetingRepository.findByIdAndOwnerId(7L, 5L)).thenReturn(Optional.of(meeting(ItemArea.PRIVATE)));

        assertThatThrownBy(() -> meetingService.updateMeeting(7L, request(ItemArea.WORK)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(meetingRepository, never()).save(any());
    }

    private static Meeting meeting(ItemArea area) {
        Meeting meeting = new Meeting();
        meeting.setId(7L);
        meeting.setTitle("Lönesamtal");
        meeting.setArea(area);
        return meeting;
    }

    private static MeetingRequestDTO request(ItemArea area) {
        MeetingRequestDTO request = new MeetingRequestDTO();
        request.setTitle("Lönesamtal");
        request.setStartTimestamp(LocalDateTime.of(2027, 1, 11, 10, 0));
        request.setEndTimestamp(LocalDateTime.of(2027, 1, 11, 11, 0));
        request.setArea(area);
        return request;
    }
}
