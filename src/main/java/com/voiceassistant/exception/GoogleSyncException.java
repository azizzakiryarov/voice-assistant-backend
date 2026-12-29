package com.voiceassistant.exception;

/** The change was not made, because Google could not be updated and the two would no longer agree. */
public class GoogleSyncException extends RuntimeException {
    public GoogleSyncException(String message) {
        super(message);
    }
}
