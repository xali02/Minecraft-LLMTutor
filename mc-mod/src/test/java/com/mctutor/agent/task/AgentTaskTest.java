package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentTaskTest
{
    private static TaskStep step(String name, int attempts)
    {
        return new TaskStep()
        {
            @Override public String describe() { return name; }
            @Override public Skill createSkill(AgentContext context) { throw new UnsupportedOperationException(); }
            @Override public int maxAttempts() { return attempts; }
        };
    }

    private static final ReplanHandler NEVER = (task, context, feedback) -> new CompletableFuture<>();

    @Test
    void runsStepsInOrderToCompletion()
    {
        AgentTask task = new AgentTask("goal", AgentTask.PRIORITY_NORMAL, List.of(step("a", 1), step("b", 1)), null, 0);
        assertEquals(AgentTask.Next.RUN_STEP, task.begin());
        assertEquals(AgentTask.Next.RUN_STEP, task.stepSucceeded("did a"));
        assertEquals("b", task.currentStep().orElseThrow().describe());
        assertEquals(AgentTask.Next.DONE, task.stepSucceeded("did b"));
        assertEquals(AgentTask.State.COMPLETED, task.state());
    }

    @Test
    void retriesTransientFailureThenFailsWithoutPlanner()
    {
        AgentTask task = new AgentTask("goal", 50, List.of(step("a", 2)), null, 0);
        task.begin();
        SkillResult timeout = SkillResult.failure(FailureReason.TIMEOUT, "slow");
        assertEquals(AgentTask.Next.RUN_STEP, task.stepFailed(timeout));
        assertEquals(AgentTask.Next.DONE, task.stepFailed(timeout));
        assertEquals(AgentTask.State.FAILED, task.state());
        assertTrue(task.outcome().contains("TIMEOUT"));
    }

    @Test
    void interruptionsDoNotConsumeAttempts()
    {
        AgentTask task = new AgentTask("goal", 50, List.of(step("a", 1)), null, 0);
        task.begin();
        for (int i = 0; i < 5; i++)
        {
            assertEquals(AgentTask.Next.RUN_STEP, task.stepFailed(SkillResult.failure(FailureReason.INTERRUPTED, "combat")));
        }
        assertEquals(0, task.attempts());
        assertEquals(AgentTask.State.RUNNING, task.state());
    }

    @Test
    void permanentFailureGoesStraightToReplanAndAppliesNewSteps()
    {
        AgentTask task = new AgentTask("goal", 50, List.of(step("a", 3), step("b", 3)), NEVER, 1);
        task.begin();
        assertEquals(AgentTask.Next.REPLAN, task.stepFailed(SkillResult.failure(FailureReason.WRONG_TOOL, "need pickaxe")));
        assertEquals(AgentTask.State.WAITING_FOR_PLAN, task.state());
        assertEquals(AgentTask.Next.RUN_STEP, task.applyPlan(List.of(step("craft pickaxe", 1), step("a", 1))));
        assertEquals("craft pickaxe", task.currentStep().orElseThrow().describe());
        assertEquals(2, task.stepCount());
        // replan budget is spent: the next failure ends the task
        assertEquals(AgentTask.Next.DONE, task.stepFailed(SkillResult.failure(FailureReason.NOT_FOUND, "no logs")));
        assertEquals(AgentTask.State.FAILED, task.state());
    }

    @Test
    void plannerOnlyTaskAsksForFirstPlan()
    {
        AgentTask task = new AgentTask("collect logs", 50, List.of(), NEVER, 2);
        assertEquals(AgentTask.Next.REPLAN, task.begin());
        assertEquals(AgentTask.Next.DONE, task.declareDone("already have logs"));
        assertEquals(AgentTask.State.COMPLETED, task.state());
    }

    @Test
    void pauseResumeAndCancel()
    {
        AgentTask task = new AgentTask("goal", 50, List.of(step("a", 1)), null, 0);
        task.begin();
        task.pause();
        assertEquals(AgentTask.State.PAUSED, task.state());
        assertFalse(task.isRunnable());
        assertTrue(task.resume());
        assertTrue(task.isRunnable());
        task.cancel("player");
        assertEquals(AgentTask.State.CANCELLED, task.state());
        assertThrows(IllegalStateException.class, () -> task.stepSucceeded("late"));
    }

    @Test
    void finishedCallbackFiresOnce()
    {
        int[] calls = {0};
        AgentTask task = AgentTask.single("goal", 50, step("a", 1)).onFinished(t -> calls[0]++);
        task.begin();
        task.stepSucceeded("ok");
        task.cancel("ignored after completion");
        assertEquals(1, calls[0]);
    }
}
