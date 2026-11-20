package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;

import java.util.List;

/**
 * A step that obtains something a failed step lacked. {@code key} names the need (for example
 * {@code tool:minecraft:stone_pickaxe}); a task inserts each key at most once.
 */
public record Prerequisite(String key, TaskStep step)
{
    /** Works out prerequisites from a failed skill. Returns an empty list when nothing helps. */
    @FunctionalInterface
    public interface Resolver
    {
        List<Prerequisite> resolve(AgentContext context, Skill skill, SkillResult result);

        Resolver NONE = (context, skill, result) -> List.of();
    }
}
