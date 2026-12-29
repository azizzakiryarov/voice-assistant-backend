package com.voiceassistant.controller;

import com.voiceassistant.dto.DayPrioritiesRequestDTO;
import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.service.DayPlanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/voice-assistent/days")
@RequiredArgsConstructor
public class DayPlanController {

    private final DayPlanService dayPlanService;

    @PutMapping("/{day}/priorities")
    public List<TodoItemResponseDTO> choosePriorities(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day,
            @Valid @RequestBody DayPrioritiesRequestDTO request) {
        return dayPlanService.choosePriorities(day, request.todoIds());
    }
}
