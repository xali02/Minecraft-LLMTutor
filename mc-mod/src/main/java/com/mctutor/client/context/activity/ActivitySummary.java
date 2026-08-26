package com.mctutor.client.context.activity;

import java.util.List;

/**
 * Aggregated view of recent player activities for context transmission.
 * Produced by {@link ActivitySummarizer}; maps to {@code context.activities} in the contract.
 */
public record ActivitySummary(
        long windowMillis,
        int totalEvents,
        List<TypeSummary> byType)
{
    public ActivitySummary
    {
        byType = List.copyOf(byType);
    }

    /**
     * Per-type counts with the most frequent subjects.
     */
    public record TypeSummary(
            ActivityType type,
            int totalCount,
            List<SubjectCount> topSubjects)
    {
        public TypeSummary
        {
            topSubjects = List.copyOf(topSubjects);
        }
    }

    /**
     * Occurrence count for one subject within an activity type.
     */
    public record SubjectCount(String subject, int count)
    {
    }
}
