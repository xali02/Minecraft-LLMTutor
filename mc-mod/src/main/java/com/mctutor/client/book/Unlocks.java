package com.mctutor.client.book;

import com.mctutor.quest.Chapter;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestProgress;
import com.mctutor.quest.QuestStatus;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * Quests unlocked since the book was last open. The book remembers which quests it has shown as
 * available ({@link BookState#seen}); on opening, every available quest it has not seen is new and
 * flashes once when it is first drawn. A new quest that is not drawn before the book closes stays
 * new for the next opening.
 */
public final class Unlocks
{
    private Unlocks()
    {
    }

    /** Ids of the quests of {@code graph} that are available now (not done, every core prerequisite done). */
    public static Set<String> available(QuestGraph graph, QuestProgress progress)
    {
        Set<String> out = new TreeSet<>();
        for (Chapter chapter : graph.chapters())
        {
            for (Quest quest : chapter.quests())
            {
                if (progress.status(quest, graph) == QuestStatus.AVAILABLE)
                {
                    out.add(quest.id());
                }
            }
        }
        return out;
    }

    /**
     * The available quests not seen before. With nothing remembered ({@code seen} is {@code null},
     * the book's first opening in this world) none is new.
     */
    public static Set<String> fresh(Set<String> seen, Set<String> available)
    {
        if (seen == null)
        {
            return Set.of();
        }
        Set<String> out = new TreeSet<>(available);
        out.removeAll(seen);
        return out;
    }

    /**
     * What to remember when the book closes: everything seen before and everything available now,
     * except the new quests that were never drawn (they flash at the next opening).
     *
     * @param fresh the new quests found when the book opened
     * @param shown the new quests drawn (and flashed) while it was open
     */
    public static Set<String> remember(Set<String> seen, Set<String> available, Set<String> fresh, Set<String> shown)
    {
        Set<String> out = new TreeSet<>(available);
        if (seen != null)
        {
            out.addAll(seen);
        }
        Set<String> unshown = new HashSet<>(fresh);
        unshown.removeAll(shown);
        out.removeAll(unshown);
        return out;
    }
}
