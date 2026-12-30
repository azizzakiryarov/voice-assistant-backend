package com.voiceassistant.controller;

import com.voiceassistant.dto.DayReviewDTO;
import com.voiceassistant.service.DayReviewService;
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

@RestController
@RequestMapping("/api/voice-assistent/days/{day}/review")
@RequiredArgsConstructor
public class DayReviewController {

    private final DayReviewService dayReviewService;

    @GetMapping
    public DayReviewDTO find(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return dayReviewService.find(day);
    }

    @PutMapping
    public DayReviewDTO save(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day,
                             @Valid @RequestBody DayReviewDTO answers) {
        return dayReviewService.save(day, answers);
    }
}
