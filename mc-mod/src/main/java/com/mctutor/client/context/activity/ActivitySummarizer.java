package com.mctutor.client.context.activity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure aggregation of raw {@link ActivityEvent} logs into a bounded Top-N summary.
 */
public final class ActivitySummarizer
{
    public static final int DEFAULT_TOP_N = 5;

    private ActivitySummarizer()
    {
    }

    public static ActivitySummary summarize(ActivityLog log)
    {
        return summarize(log.snapshot(), log.timeWindowMillis(), DEFAULT_TOP_N);
    }

    public static ActivitySummary summarize(ActivityLog log, int topN)
    {
        return summarize(log.snapshot(), log.timeWindowMillis(), topN);
    }

    public static ActivitySummary summarize(List<ActivityEvent> events, long windowMillis, int topN)
    {
        if (events == null)
        {
            throw new IllegalArgumentException("events must not be null");
        }
        if (windowMillis <= 0)
        {
            throw new IllegalArgumentException("windowMillis must be positive");
        }
        if (topN <= 0)
        {
            throw new IllegalArgumentException("topN must be positive");
        }

        Map<ActivityType, Map<String, Integer>> countsByType = new EnumMap<>(ActivityType.class);

        for (ActivityEvent event : events)
        {
            countsByType
                    .computeIfAbsent(event.type(), ignored -> new HashMap<>())
                    .merge(event.subject(), 1, Integer::sum);
        }

        List<ActivitySummary.TypeSummary> typeSummaries = new ArrayList<>();

        for (Map.Entry<ActivityType, Map<String, Integer>> entry : countsByType.entrySet())
        {
            ActivityType type = entry.getKey();
            Map<String, Integer> subjectCounts = entry.getValue();

            int typeTotal = subjectCounts.values().stream().mapToInt(Integer::intValue).sum();
            List<ActivitySummary.SubjectCount> topSubjects = subjectCounts.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                            .thenComparing(Map.Entry.comparingByKey()))
                    .limit(topN)
                    .map(e -> new ActivitySummary.SubjectCount(e.getKey(), e.getValue()))
                    .toList();

            typeSummaries.add(new ActivitySummary.TypeSummary(type, typeTotal, topSubjects));
        }

        typeSummaries.sort(Comparator.comparingInt(ActivitySummary.TypeSummary::totalCount).reversed());

        return new ActivitySummary(windowMillis, events.size(), typeSummaries);
    }
}
