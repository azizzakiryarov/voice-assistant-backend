package com.voiceassistant.controller;

import com.voiceassistant.dto.HabitDTO;
import com.voiceassistant.exception.GlobalExceptionHandler;
import com.voiceassistant.exception.ResourceNotFoundException;
import com.voiceassistant.service.HabitService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;

import static com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HabitControllerTest {

    private static final String URL = "/api/voice-assistent/habits";
    private static final LocalDate DAY = LocalDate.of(2027, 3, 15);

    private final HabitService service = mock(HabitService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HabitController(service))
            .setMessageConverters(new MappingJackson2HttpMessageConverter(
                    new Jackson2ObjectMapperBuilder().featuresToDisable(WRITE_DATES_AS_TIMESTAMPS).build()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void returnsTheHabitsWithTheirDays() throws Exception {
        when(service.find(DAY.minusDays(6), DAY)).thenReturn(List.of(new HabitDTO(1L, "Läsa", List.of(DAY))));

        mockMvc.perform(get(URL).param("from", "2027-03-09").param("to", "2027-03-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Läsa"))
                .andExpect(jsonPath("$[0].doneDays[0]").value("2027-03-15"));
    }

    @Test
    void addsMarksAndRemoves() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Läsa\"}"))
                .andExpect(status().isNoContent());
        mockMvc.perform(put(URL + "/1/days/2027-03-15")).andExpect(status().isNoContent());
        mockMvc.perform(delete(URL + "/1/days/2027-03-15")).andExpect(status().isNoContent());
        mockMvc.perform(delete(URL + "/1")).andExpect(status().isNoContent());

        verify(service).add("Läsa");
        verify(service).setDone(1L, DAY, true);
        verify(service).setDone(1L, DAY, false);
        verify(service).remove(1L);
    }

    @Test
    void aHabitNeedsAShortName() throws Exception {
        for (String name : List.of(" ", "a".repeat(101))) {
            mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void anUnknownHabitIsNotFound() throws Exception {
        doThrow(new ResourceNotFoundException("Vanan finns inte: 9")).when(service).setDone(9L, DAY, true);

        mockMvc.perform(put(URL + "/9/days/2027-03-15")).andExpect(status().isNotFound());
    }
}
