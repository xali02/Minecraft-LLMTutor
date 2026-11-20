package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.block.GatherBlocksSkill;

/** Steps whose progress survives interruption. */
public final class TaskSteps
{
    public static final int DEFAULT_EXPLORE_DISTANCE = 48;

    private TaskSteps()
    {
    }

    /**
     * Gather {@code count} blocks in total across attempts: each new attempt only asks for what is
     * still missing, counted from blocks the previous attempts verifiably mined.
     */
    public static TaskStep gather(BlockMatcher matcher, int count, int radius)
    {
        return gather(matcher, count, radius, DEFAULT_EXPLORE_DISTANCE);
    }

    /** Like {@link #gather(BlockMatcher, int, int)}, exploring up to {@code exploreDistance} when nothing is in range. */
    public static TaskStep gather(BlockMatcher matcher, int count, int radius, int exploreDistance)
    {
        return new TaskStep()
        {
            private int minedSoFar;
            private final java.util.List<net.minecraft.core.BlockPos> dropSites = new java.util.ArrayList<>();

            @Override
            public String describe()
            {
                return "gather " + count + "x " + matcher.label() + " (" + minedSoFar + " done)";
            }

            @Override
            public Skill createSkill(AgentContext context)
            {
                return new GatherBlocksSkill(matcher, count - minedSoFar, radius, exploreDistance, dropSites);
            }

            @Override
            public void onSkillEnded(Skill skill, SkillResult result)
            {
                if (skill instanceof GatherBlocksSkill gather)
                {
                    minedSoFar += gather.mined();
                    dropSites.clear();
                    dropSites.addAll(gather.uncollected());
                }
            }

            @Override
            public boolean isSatisfied(AgentContext context)
            {
                return minedSoFar >= count && dropSites.isEmpty();
            }

            @Override
            public int maxAttempts()
            {
                return 2;
            }
        };
    }
}
