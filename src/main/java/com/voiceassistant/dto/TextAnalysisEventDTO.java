package com.voiceassistant.dto;

import com.voiceassistant.model.ItemArea;

public record TextAnalysisEventDTO(
        String title,
        String description,
        String startDateTime,
        String endDateTime,
        Boolean allDay,
        String location,
        ItemCategory category,
        Urgency urgency,
        Double confidence,
        Boolean requiresConfirmation,
        String sourceText,
        ItemArea area
) {
    /** A suggestion. The user chooses the area when approving it. */
    public TextAnalysisEventDTO(
            String title,
            String description,
            String startDateTime,
            String endDateTime,
            Boolean allDay,
            String location,
            ItemCategory category,
            Urgency urgency,
            Double confidence,
            Boolean requiresConfirmation,
            String sourceText) {
        this(title, description, startDateTime, endDateTime, allDay, location, category, urgency, confidence, requiresConfirmation, sourceText, null);
    }
}
