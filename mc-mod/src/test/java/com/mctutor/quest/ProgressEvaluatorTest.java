package com.mctutor.quest;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressEvaluatorTest
{
    private static Quest quest(QuestKind kind, String target, int count, String... prerequisites)
    {
        return new Quest(Quest.idFor("m", kind, target), target, "", "minecraft:stone", kind, new QuestTarget(target, count),
                List.of(prerequisites), List.of());
    }

    @Test
    void eachKindIsCheckedAgainstItsObservation()
    {
        Quest obtain = quest(QuestKind.OBTAIN_ITEM, "m:gear", 4);
        Quest craft = quest(QuestKind.CRAFT_ITEM, "m:press", 1, obtain.id());
        Quest dim = quest(QuestKind.VISIT_DIMENSION, "m:sky", 1);
        Quest adv = quest(QuestKind.ADVANCEMENT, "m:root", 1);
        Quest use = quest(QuestKind.USE_BLOCK, "m:altar", 1);
        Quest kill = quest(QuestKind.KILL_ENTITY, "m:boss", 1);
        Quest read = quest(QuestKind.READ, "", 1);
        QuestGraph graph = new QuestGraph("f", "t", Map.of(), List.of(new Chapter("m", "M", "", null, null,
                List.of(obtain, craft, dim, adv, use, kill, read), null)), List.of());
        QuestProgress progress = new QuestProgress();

        ProgressEvaluator.Observation few = new ProgressEvaluator.Observation(Map.of("m:gear", 3), Set.of(),
                Set.of("minecraft:overworld"), Set.of(), Set.of(), Set.of());
        assertEquals(List.of(), ProgressEvaluator.newlyDone(graph, progress, few));

        ProgressEvaluator.Observation all = new ProgressEvaluator.Observation(Map.of("m:gear", 4), Set.of("m:root"),
                Set.of("m:sky"), Set.of("m:press"), Set.of("m:altar"), Set.of("m:boss"));
        List<Quest> done = ProgressEvaluator.newlyDone(graph, progress, all);
        assertEquals(List.of(obtain, craft, dim, adv, use, kill), done);

        // Completing the gear unlocks the press; the press can also be done before (no gating on completion).
        progress.complete(obtain.id(), 1);
        assertEquals(List.of(craft), ProgressEvaluator.unlockedBy(graph, progress, List.of(obtain)));
        assertTrue(ProgressEvaluator.newlyDone(graph, progress, all).stream().noneMatch(q -> q.equals(obtain)));
    }
}
