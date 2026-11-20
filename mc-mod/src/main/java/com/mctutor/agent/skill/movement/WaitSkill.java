package com.mctutor.agent.skill.movement;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;

/** Stands still for a while (a furnace to finish, a crop to grow, the player to catch up). */
public final class WaitSkill implements Skill
{
    private final int ticks;
    private long until;

    public WaitSkill(int ticks)
    {
        this.ticks = ticks;
    }

    @Override public String name() { return "wait"; }
    @Override public String describe() { return "wait " + ticks / 20 + "s"; }
    @Override public int timeoutTicks() { return ticks + 40; }

    @Override
    public SkillResult start(AgentContext context)
    {
        context.companion().getNavigation().stop();
        until = context.gameTime() + ticks;
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        return context.gameTime() >= until ? SkillResult.success("waited " + ticks / 20 + "s") : SkillResult.running();
    }
}
