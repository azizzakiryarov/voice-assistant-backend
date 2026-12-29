package com.voiceassistant.controller;

import com.voiceassistant.dto.CalendarResponseDTO;
import com.voiceassistant.dto.CalendarResponseDTO.CalendarDTO;
import com.voiceassistant.dto.CalendarResponseDTO.EventDTO;
import com.voiceassistant.exception.GlobalExceptionHandler;
import com.voiceassistant.exception.GoogleSyncException;
import com.voiceassistant.service.CalendarOverviewService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CalendarControllerTest {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 4);

    private CalendarOverviewService service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = mock(CalendarOverviewService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new CalendarController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void returnsCalendarsAndEvents() throws Exception {
        when(service.read(DAY, DAY.plusDays(6))).thenReturn(new CalendarResponseDTO(
                List.of(new CalendarDTO("family", "Familj", "#9fe1e7")),
                List.of(new EventDTO("family", "Fotboll", DAY.atTime(17, 0), DAY.atTime(18, 0), false, null)),
                List.of()));

        mockMvc.perform(get("/api/voice-assistent/calendar?from=2027-03-04&to=2027-03-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calendars[0].name").value("Familj"))
                .andExpect(jsonPath("$.events[0].title").value("Fotboll"))
                .andExpect(jsonPath("$.events[0].allDay").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?from=2027-03-04", "?from=2027-03-04&to=i%20morgon"})
    void missingOrUnreadableDaysAreABadRequest(String days) throws Exception {
        mockMvc.perform(get("/api/voice-assistent/calendar" + days)).andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void googleNotAnsweringIsAConflictWithAnExplanation() throws Exception {
        when(service.read(any(), any())).thenThrow(new GoogleSyncException("Google Kalender svarar inte just nu."));

        mockMvc.perform(get("/api/voice-assistent/calendar?from=2027-03-04&to=2027-03-04"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Google Kalender svarar inte just nu."));
    }
}
