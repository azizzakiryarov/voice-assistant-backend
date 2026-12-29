package com.voiceassistant.controller;

import com.voiceassistant.dto.FocusSessionCountDTO;
import com.voiceassistant.dto.FocusSessionRequestDTO;
import com.voiceassistant.service.FocusSessionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/voice-assistent/todos/{todoId}/focus-sessions")
@RequiredArgsConstructor
public class FocusSessionController {

    private final FocusSessionService focusSessionService;

    @PostMapping
    public FocusSessionCountDTO finish(@PathVariable Long todoId, @Valid @RequestBody FocusSessionRequestDTO request) {
        return focusSessionService.finish(todoId, request.startedAt(), request.minutes());
    }
}
