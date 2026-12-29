package com.voiceassistant.dto;

import lombok.Data;

@Data
public class VoiceCommandApprovalResponseDTO {
    private VoiceCommandType type;
    private Object saved;
    private boolean googleSynced;
    private String googleService;
    /** Why Google was not updated, when there is something the user can do about it. */
    private String message;
}
