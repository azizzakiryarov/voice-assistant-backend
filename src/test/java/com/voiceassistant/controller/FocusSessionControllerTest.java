package com.voiceassistant.controller;

import com.voiceassistant.dto.FocusSessionCountDTO;
import com.voiceassistant.exception.GlobalExceptionHandler;
import com.voiceassistant.service.FocusSessionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FocusSessionControllerTest {

    private static final String URL = "/api/voice-assistent/todos/7/focus-sessions";

    private final FocusSessionService service = mock(FocusSessionService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new FocusSessionController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void returnsHowManySessionsTheTodoHas() throws Exception {
        when(service.finish(7L, Instant.parse("2027-03-04T08:00:00.123Z"), 30))
                .thenReturn(new FocusSessionCountDTO(7L, 2));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startedAt\":\"2027-03-04T08:00:00.123Z\",\"minutes\":30}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.todoId").value(7))
                .andExpect(jsonPath("$.focusSessions").value(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"minutes\":30}",
            "{\"startedAt\":\"i morse\",\"minutes\":30}",
            "{\"startedAt\":\"2027-03-04T08:00:00Z\"}",
            "{\"startedAt\":\"2027-03-04T08:00:00Z\",\"minutes\":61}"})
    void anIncompleteOrImpossibleSessionIsABadRequest(String body) throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }
}
