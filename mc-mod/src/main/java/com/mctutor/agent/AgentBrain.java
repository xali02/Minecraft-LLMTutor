package com.mctutor.agent;

import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.observe.WorldObserver;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.SkillRunner;
import com.mctutor.agent.task.TaskManager;

import java.util.function.Consumer;

/**
 * Per-companion agent state, ticked from the entity's server AI step: the world observer and the
 * task manager that drives the skill runner.
 */
public final class AgentBrain
{
    private final AgentContext context;
    private final SkillRunner runner = new SkillRunner();
    private final TaskManager tasks;

    public AgentBrain(CompanionEntity companion)
    {
        this.context = new AgentContext(companion, new WorldObserver(companion));
        this.tasks = new TaskManager(context, runner);
    }

    public AgentContext context()
    {
        return context;
    }

    public TaskManager tasks()
    {
        return tasks;
    }

    public SkillRunner runner()
    {
        return runner;
    }

    public void tick()
    {
        context.observer().tick();
        tasks.tick();
        runner.tick(context);
    }

    /** Runs one skill directly (used by commands and tests). */
    public void runSkill(Skill skill, Consumer<SkillResult> onDone)
    {
        runner.run(context, skill, onDone);
    }
}
