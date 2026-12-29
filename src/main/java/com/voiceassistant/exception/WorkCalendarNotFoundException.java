package com.voiceassistant.exception;

import java.io.IOException;

public class WorkCalendarNotFoundException extends IOException {
    public WorkCalendarNotFoundException(String calendarName) {
        super("Kalendern \"" + calendarName + "\" finns inte i ditt Google-konto, eller så får du inte ändra i den.");
    }
}
