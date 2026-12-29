package com.voiceassistant.dto;

import com.voiceassistant.model.ItemArea;

public record TextAnalysisTodoDTO(
        String title,
        String description,
        String deadline,
        DeadlineType deadlineType,
        TextAnalysisRecurrenceDTO recurrence,
        ItemCategory category,
        Urgency urgency,
        Double confidence,
        Boolean requiresConfirmation,
        String sourceText,
        ItemArea area
) {
    /** A suggestion. The user chooses the area when approving it. */
    public TextAnalysisTodoDTO(
            String title,
            String description,
            String deadline,
            DeadlineType deadlineType,
            TextAnalysisRecurrenceDTO recurrence,
            ItemCategory category,
            Urgency urgency,
            Double confidence,
            Boolean requiresConfirmation,
            String sourceText) {
        this(title, description, deadline, deadlineType, recurrence, category, urgency, confidence, requiresConfirmation, sourceText, null);
    }
}
