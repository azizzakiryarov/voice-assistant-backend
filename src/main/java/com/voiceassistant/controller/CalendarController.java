package com.voiceassistant.controller;

import com.voiceassistant.dto.CalendarResponseDTO;
import com.voiceassistant.service.CalendarOverviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/voice-assistent/calendar")
@RequiredArgsConstructor
public class CalendarController {

    private final CalendarOverviewService calendarOverviewService;

    /** Both days are included. */
    @GetMapping
    public CalendarResponseDTO read(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return calendarOverviewService.read(from, to);
    }
}
