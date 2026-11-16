package com.mctutor.agent.combat;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskManager;
import com.mctutor.agent.task.TaskStep;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

/**
 * Watches for threats and interrupts whatever the companion is doing with an urgent combat task.
 * The interrupted task is suspended by the {@link TaskManager} and resumes when combat ends.
 * Runs every {@link #CHECK_TICKS} ticks or immediately after the companion is hurt.
 */
public final class ThreatMonitor
{
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int CHECK_TICKS = 10;

    private final AgentContext context;
    private final TaskManager tasks;
    private AgentTask combat;
    private boolean checkNow;
    private boolean enabled = true;

    public ThreatMonitor(AgentContext context, TaskManager tasks)
    {
        this.context = context;
        this.tasks = tasks;
    }

    public void setEnabled(boolean enabled)
    {
        this.enabled = enabled;
    }

    public void onHurt()
    {
        checkNow = true;
    }

    public boolean inCombat()
    {
        return combat != null && !combat.state().isFinished();
    }

    public void tick()
    {
        if (!enabled || inCombat() || !checkNow && context.gameTime() % CHECK_TICKS != 0)
        {
            return;
        }
        checkNow = false;
        if (context.observer().nearbyHostiles().isEmpty())
        {
            return;
        }
        CombatEvaluator.Decision decision = CombatSnapshot.evaluate(context);
        if (decision.action() == CombatEvaluator.Action.IGNORE)
        {
            return;
        }
        LOGGER.info("Companion {} threat detected, interrupting: {}", context.companion().getId(), decision);
        combat = AgentTask.single("handle threat: " + decision, AgentTask.PRIORITY_URGENT,
                TaskStep.once(new CombatSkill()));
        combat.onFinished(task -> context.companion().say("Combat over: " + task.outcome()));
        tasks.submit(combat);
    }
}
