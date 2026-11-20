package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.Skill;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PrerequisiteTest
{
    private static TaskStep step(String name)
    {
        return new TaskStep()
        {
            @Override public String describe() { return name; }
            @Override public Skill createSkill(AgentContext context) { throw new UnsupportedOperationException(); }
        };
    }

    private static Prerequisite need(String key)
    {
        return new Prerequisite(key, step("get " + key));
    }

    @Test
    void insertsBeforeTheFailedStepAndRetriesIt()
    {
        AgentTask task = new AgentTask("iron pickaxe", 50, List.of(step("mine iron"), step("craft pickaxe")), null, 0);
        task.begin();
        assertEquals(AgentTask.Next.RUN_STEP, task.insertPrerequisites(List.of(need("tool:stone_pickaxe"))).orElseThrow());
        assertEquals("get tool:stone_pickaxe", task.currentStep().orElseThrow().describe());
        task.stepSucceeded("crafted");
        assertEquals("mine iron", task.currentStep().orElseThrow().describe());
        assertEquals(3, task.stepCount());
    }

    @Test
    void eachNeedIsInsertedAtMostTwice()
    {
        AgentTask task = new AgentTask("goal", 50, List.of(step("a")), null, 0);
        task.begin();
        assertTrue(task.insertPrerequisites(List.of(need("item:logs"))).isPresent());
        task.stepSucceeded("got logs");
        assertTrue(task.insertPrerequisites(List.of(need("item:logs"))).isPresent(), "a second try for a partly met need");
        task.stepSucceeded("got more logs");
        assertFalse(task.insertPrerequisites(List.of(need("item:logs"))).isPresent(), "a need that keeps failing must not loop");
    }

    @Test
    void theChainIsBounded()
    {
        AgentTask task = new AgentTask("goal", 50, List.of(step("a")), null, 0);
        task.begin();
        List<Prerequisite> many = new ArrayList<>();
        for (int i = 0; i <= AgentTask.MAX_PREREQUISITES; i++)
        {
            many.add(need("n" + i));
        }
        assertFalse(task.insertPrerequisites(many).isPresent());
        assertTrue(task.insertPrerequisites(many.subList(0, 3)).isPresent());
    }

    @Test
    void stepsBuiltFromOneSkillInstanceAreNotRetryable()
    {
        assertFalse(TaskStep.once(com.mctutor.agent.skill.movement.SimpleMovementSkills.stop()).retryable());
        assertTrue(step("x").retryable());
    }
}
