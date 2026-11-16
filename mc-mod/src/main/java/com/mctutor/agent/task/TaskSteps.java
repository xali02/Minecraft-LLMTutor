package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.block.GatherBlocksSkill;

/** Steps whose progress survives interruption. */
public final class TaskSteps
{
    private TaskSteps()
    {
    }

    /**
     * Gather {@code count} blocks in total across attempts: each new attempt only asks for what is
     * still missing, counted from blocks the previous attempts verifiably mined.
     */
    public static TaskStep gather(BlockMatcher matcher, int count, int radius)
    {
        return new TaskStep()
        {
            private int minedSoFar;

            @Override
            public String describe()
            {
                return "gather " + count + "x " + matcher.label() + " (" + minedSoFar + " done)";
            }

            @Override
            public Skill createSkill(AgentContext context)
            {
                return new GatherBlocksSkill(matcher, count - minedSoFar, radius);
            }

            @Override
            public void onSkillEnded(Skill skill, SkillResult result)
            {
                if (skill instanceof GatherBlocksSkill gather)
                {
                    minedSoFar += gather.mined();
                }
            }

            @Override
            public boolean isSatisfied(AgentContext context)
            {
                return minedSoFar >= count;
            }

            @Override
            public int maxAttempts()
            {
                return 2;
            }
        };
    }
}
