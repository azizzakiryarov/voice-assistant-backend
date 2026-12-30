package com.voiceassistant.controller;

import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.dto.WeekReviewDTO;
import com.voiceassistant.exception.GlobalExceptionHandler;
import com.voiceassistant.service.WeekPlanService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WeekPlanControllerTest {

    private static final String URL = "/api/voice-assistent/weeks/2027-03-15";
    private static final LocalDate MONDAY = LocalDate.of(2027, 3, 15);

    private final WeekPlanService service = mock(WeekPlanService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new WeekPlanController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void readsAndSavesTheAnswers() throws Exception {
        WeekReviewDTO answers = new WeekReviewDTO("Lugn vecka", null, null);
        when(service.find(MONDAY)).thenReturn(answers);
        when(service.save(MONDAY, answers)).thenReturn(answers);

        mockMvc.perform(get(URL + "/review"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intention").value("Lugn vecka"))
                .andExpect(jsonPath("$.wins").isEmpty());
        mockMvc.perform(put(URL + "/review").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"intention\":\"Lugn vecka\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intention").value("Lugn vecka"));
    }

    @Test
    void returnsTheChosenTodosWithTheirPlace() throws Exception {
        TodoItemResponseDTO todo = new TodoItemResponseDTO();
        todo.setId(7L);
        todo.setChosenWeek(MONDAY);
        todo.setWeekPriority(1);
        when(service.choosePriorities(MONDAY, List.of(7L))).thenReturn(List.of(todo));

        mockMvc.perform(put(URL + "/priorities").contentType(MediaType.APPLICATION_JSON).content("{\"todoIds\":[7]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].weekPriority").value(1));
    }

    @Test
    void aTooLongTextOrAMissingChoiceIsABadRequest() throws Exception {
        mockMvc.perform(put(URL + "/review").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lessons\":\"" + "a".repeat(2001) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(URL + "/priorities").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }
}
