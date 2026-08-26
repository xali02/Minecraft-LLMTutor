package com.mctutor.client.context.activity;

import java.util.Objects;

/**
 * One recorded player activity with a wall-clock timestamp.
 * Maps to a raw log entry before {@code ActivitySummarizer} aggregation.
 */
public record ActivityEvent(
        ActivityType type,
        long timestampMillis,
        String subject,
        String detail){
    public ActivityEvent{
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(subject, "subject");
        detail = detail != null ? detail : "";
    }

    /**
     * Creates an event stamped with the current time.
     */
    public static ActivityEvent now(ActivityType type, String subject, String detail){
        return new ActivityEvent(type, System.currentTimeMillis(), subject, detail);
    }
}
