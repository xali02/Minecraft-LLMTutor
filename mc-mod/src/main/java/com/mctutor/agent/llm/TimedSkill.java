package com.mctutor.agent.llm;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;

/** Runs an open-ended skill (like follow) for a fixed time, then reports success. */
final class TimedSkill implements Skill
{
    private final Skill inner;
    private final int ticks;
    private int elapsed;

    TimedSkill(Skill inner, int ticks)
    {
        this.inner = inner;
        this.ticks = ticks;
    }

    @Override public String name() { return inner.name(); }
    @Override public String describe() { return inner.describe() + " for " + ticks / 20 + "s"; }
    @Override public int timeoutTicks() { return ticks + 20; }

    @Override
    public SkillResult start(AgentContext context)
    {
        return inner.start(context);
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (++elapsed >= ticks)
        {
            return SkillResult.success("followed for " + ticks / 20 + "s, now " +
                    context.companion().owner().map(p -> Math.round(p.distanceTo(context.companion())) + " blocks from owner")
                            .orElse("owner offline"));
        }
        return inner.tick(context);
    }

    @Override
    public void stop(AgentContext context)
    {
        inner.stop(context);
    }
}
