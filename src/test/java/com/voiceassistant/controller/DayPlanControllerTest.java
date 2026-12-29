package com.voiceassistant.controller;

import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.exception.GlobalExceptionHandler;
import com.voiceassistant.service.DayPlanService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DayPlanControllerTest {

    private DayPlanService dayPlanService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        dayPlanService = mock(DayPlanService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new DayPlanController(dayPlanService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void returnsTheChosenTodosWithTheirPriority() throws Exception {
        TodoItemResponseDTO todo = new TodoItemResponseDTO();
        todo.setId(7L);
        todo.setPriority(1);
        when(dayPlanService.choosePriorities(LocalDate.of(2027, 3, 4), List.of(7L))).thenReturn(List.of(todo));

        mockMvc.perform(put("/api/voice-assistent/days/2027-03-04/priorities")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"todoIds\":[7]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].priority").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"todoIds\":null}", "{\"todoIds\":[null]}"})
    void aMissingChoiceIsABadRequest(String body) throws Exception {
        mockMvc.perform(put("/api/voice-assistent/days/2027-03-04/priorities")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(dayPlanService);
    }

    @Test
    void somethingThatIsNotADateIsABadRequest() throws Exception {
        mockMvc.perform(put("/api/voice-assistent/days/i-morgon/priorities")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"todoIds\":[]}"))
                .andExpect(status().isBadRequest());
    }
}
