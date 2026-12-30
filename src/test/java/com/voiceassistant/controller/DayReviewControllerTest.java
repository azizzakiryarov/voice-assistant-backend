package com.voiceassistant.controller;

import com.voiceassistant.dto.DayReviewDTO;
import com.voiceassistant.exception.GlobalExceptionHandler;
import com.voiceassistant.service.DayReviewService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DayReviewControllerTest {

    private static final String URL = "/api/voice-assistent/days/2027-03-04/review";
    private static final LocalDate DAY = LocalDate.of(2027, 3, 4);

    private final DayReviewService service = mock(DayReviewService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DayReviewController(service))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    void returnsWhatIsAnswered() throws Exception {
        when(service.find(DAY)).thenReturn(new DayReviewDTO(4, null, "Mötet gick bra"));

        mockMvc.perform(get(URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(4))
                .andExpect(jsonPath("$.mood").isEmpty())
                .andExpect(jsonPath("$.memory").value("Mötet gick bra"));
    }

    @Test
    void savesOnlySomeOfTheAnswers() throws Exception {
        when(service.save(DAY, new DayReviewDTO(null, 5, null))).thenReturn(new DayReviewDTO(null, 5, null));

        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"mood\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mood").value(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"score\":0}", "{\"score\":6}", "{\"mood\":6}", "{\"mood\":\"bra\"}"})
    void anImpossibleAnswerIsABadRequest(String body) throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void aTooLongTextIsABadRequest() throws Exception {
        mockMvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memory\":\"" + "a".repeat(2001) + "\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }
}
