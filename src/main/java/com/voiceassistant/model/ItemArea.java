package com.voiceassistant.model;

/**
 * Whether an item belongs to the user's private life or work. Work items stay in the planner:
 * Google only gets to know that the time is busy.
 */
public enum ItemArea {
    PRIVATE,
    WORK
}
