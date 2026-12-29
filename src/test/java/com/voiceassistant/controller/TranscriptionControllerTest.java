package com.voiceassistant.controller;

import com.voiceassistant.exception.GlobalExceptionHandler;
import com.voiceassistant.service.CommandProcessorService;
import com.voiceassistant.service.TranscriptionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TranscriptionControllerTest {

    @Test
    void workTextCannotSkipTheReview() throws Exception {
        CommandProcessorService commandProcessorService = mock(CommandProcessorService.class);
        MockMvc mockMvc = MockMvcBuilders
                .standaloneSetup(new TranscriptionController(mock(TranscriptionService.class), commandProcessorService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mockMvc.perform(post("/api/voice-assistent/text")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Lönesamtal med Anna\",\"area\":\"WORK\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(commandProcessorService);
    }
}
