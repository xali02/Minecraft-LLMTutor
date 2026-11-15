package com.mctutor.agent.skill;

import com.mctutor.agent.AgentContext;

/**
 * A reusable in-world action executed by the {@link SkillRunner} on the server thread.
 *
 * <p>Lifecycle: {@link #start} checks preconditions and may fail immediately; {@link #tick} is
 * then called every server tick until it returns a terminal result; {@link #stop} is called once
 * when the skill ends for any reason (success, failure, timeout or interruption) so it can release
 * navigation or other state. Every terminal result must come from checking the world.
 */
public interface Skill
{
    /** Stable identifier, also used by the planner and the LLM. */
    String name();

    /** One-line human readable description including the arguments, for logs and status. */
    String describe();

    /** Hard upper bound; the runner fails the skill with {@link FailureReason#TIMEOUT} past it. */
    int timeoutTicks();

    /** Precondition check. Returns a terminal result to end at once, or running to proceed. */
    SkillResult start(AgentContext context);

    SkillResult tick(AgentContext context);

    default void stop(AgentContext context)
    {
    }
}
