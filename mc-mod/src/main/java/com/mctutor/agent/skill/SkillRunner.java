package com.mctutor.agent.skill;

import com.mctutor.agent.AgentContext;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * Runs at most one skill at a time with timeout and interruption handling. Not thread safe: it is
 * owned by one companion and only touched on the server thread.
 */
public final class SkillRunner
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private Skill current;
    private Consumer<SkillResult> onDone;
    private int ticksRunning;
    private SkillResult lastResult;
    private String lastSkill = "";

    public boolean isBusy()
    {
        return current != null;
    }

    public Optional<Skill> current()
    {
        return Optional.ofNullable(current);
    }

    public Optional<SkillResult> lastResult()
    {
        return Optional.ofNullable(lastResult);
    }

    public String lastSkill()
    {
        return lastSkill;
    }

    /** Starts a skill, interrupting any running one. {@code onDone} receives the terminal result. */
    public void run(AgentContext context, Skill skill, Consumer<SkillResult> onDone)
    {
        if (current != null)
        {
            interrupt(context, "replaced by " + skill.name());
        }
        current = skill;
        this.onDone = onDone;
        ticksRunning = 0;
        LOGGER.debug("Companion {} starting skill {}", context.companion().getId(), skill.describe());
        SkillResult first = safe(() -> skill.start(context), skill);
        if (first.isTerminal())
        {
            finish(context, first);
        }
    }

    public void tick(AgentContext context)
    {
        if (current == null)
        {
            return;
        }
        ticksRunning++;
        if (ticksRunning > current.timeoutTicks())
        {
            finish(context, SkillResult.failure(FailureReason.TIMEOUT,
                    current.name() + " exceeded " + current.timeoutTicks() + " ticks"));
            return;
        }
        Skill skill = current;
        SkillResult result = safe(() -> skill.tick(context), skill);
        if (result.isTerminal() && current == skill)
        {
            finish(context, result);
        }
    }

    public void interrupt(AgentContext context, String why)
    {
        if (current != null)
        {
            finish(context, SkillResult.failure(FailureReason.INTERRUPTED, why));
        }
    }

    private void finish(AgentContext context, SkillResult result)
    {
        Skill skill = current;
        Consumer<SkillResult> callback = onDone;
        current = null;
        onDone = null;
        lastResult = result;
        lastSkill = skill.describe();
        try
        {
            skill.stop(context);
        }
        catch (RuntimeException error)
        {
            LOGGER.warn("Skill {} failed to stop cleanly", skill.name(), error);
        }
        LOGGER.info("Companion {} skill {} -> {}", context.companion().getId(), skill.describe(), result);
        if (callback != null)
        {
            callback.accept(result);
        }
    }

    private static SkillResult safe(java.util.function.Supplier<SkillResult> step, Skill skill)
    {
        try
        {
            SkillResult result = step.get();
            return result == null ? SkillResult.running() : result;
        }
        catch (RuntimeException error)
        {
            LOGGER.error("Skill {} threw", skill.name(), error);
            return SkillResult.failure(FailureReason.VERIFICATION_FAILED, "internal error: " + error);
        }
    }
}
