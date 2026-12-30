package com.voiceassistant.controller;

import com.voiceassistant.dto.PrioritiesRequestDTO;
import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.dto.WeekReviewDTO;
import com.voiceassistant.service.WeekPlanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/voice-assistent/weeks/{monday}")
@RequiredArgsConstructor
public class WeekPlanController {

    private final WeekPlanService weekPlanService;

    @GetMapping("/review")
    public WeekReviewDTO find(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate monday) {
        return weekPlanService.find(monday);
    }

    @PutMapping("/review")
    public WeekReviewDTO save(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate monday,
                              @Valid @RequestBody WeekReviewDTO answers) {
        return weekPlanService.save(monday, answers);
    }

    @PutMapping("/priorities")
    public List<TodoItemResponseDTO> choosePriorities(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate monday,
            @Valid @RequestBody PrioritiesRequestDTO request) {
        return weekPlanService.choosePriorities(monday, request.todoIds());
    }
}
