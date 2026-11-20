package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;

import java.util.function.Function;
import java.util.function.Predicate;

/**
 * One step of a task. A step builds a fresh {@link Skill} each time it is (re)started, so a
 * step interrupted by combat or a pause can resume from what has already been achieved.
 */
public interface TaskStep
{
    String describe();

    /** Builds the skill for the next attempt. Called on the server thread. */
    Skill createSkill(AgentContext context);

    /** Notified whenever an attempt ends (including interruptions), so the step can keep progress. */
    default void onSkillEnded(Skill skill, SkillResult result)
    {
    }

    /** True when the world already satisfies this step, so it can be skipped on resume. */
    default boolean isSatisfied(AgentContext context)
    {
        return false;
    }

    default int maxAttempts()
    {
        return 3;
    }

    /** False when the step cannot build a fresh skill, so prerequisites cannot be inserted before a retry. */
    default boolean retryable()
    {
        return true;
    }

    /** A step around one already-built skill instance; it is not retried (skills hold state). */
    static TaskStep once(Skill skill)
    {
        return new TaskStep()
        {
            @Override public String describe() { return skill.describe(); }
            @Override public Skill createSkill(AgentContext context) { return skill; }
            @Override public int maxAttempts() { return 1; }
            @Override public boolean retryable() { return false; }
        };
    }

    static TaskStep of(String description, Function<AgentContext, Skill> factory)
    {
        return of(description, factory, context -> false);
    }

    static TaskStep of(String description, Function<AgentContext, Skill> factory, Predicate<AgentContext> satisfied)
    {
        return new TaskStep()
        {
            @Override public String describe() { return description; }
            @Override public Skill createSkill(AgentContext context) { return factory.apply(context); }
            @Override public boolean isSatisfied(AgentContext context) { return satisfied.test(context); }
        };
    }
}
