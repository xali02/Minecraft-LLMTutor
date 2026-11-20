package com.mctutor.agent.combat;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskManager;
import com.mctutor.agent.task.TaskStep;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Watches for threats and interrupts whatever the companion is doing with an urgent combat task.
 * The interrupted task is suspended by the {@link TaskManager} and resumes when combat ends.
 * Runs every {@link #CHECK_TICKS} ticks or immediately after the companion is hurt. What counts as
 * a threat depends on the stance (see {@link CombatEvaluator#provoked}); enemies a fight gave up
 * chasing are left alone for {@link #LET_GO_TICKS}.
 */
public final class ThreatMonitor
{
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int CHECK_TICKS = 10;
    public static final int LET_GO_TICKS = 20 * 30;

    private final AgentContext context;
    private final TaskManager tasks;
    private final Map<Integer, Long> letGo = new HashMap<>();
    private AgentTask combat;
    private CombatSkill skill;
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
        boolean hurt = checkNow;
        checkNow = false;
        if (skill != null)
        {
            skill.abandoned().forEach(id -> letGo.put(id, context.gameTime() + LET_GO_TICKS));
            skill = null;
        }
        letGo.values().removeIf(until -> until < context.gameTime());
        if (context.observer().nearbyHostiles().isEmpty())
        {
            return;
        }
        // Being hit again by an enemy we let go means it is not leaving us alone after all.
        Set<Integer> ignored = hurt ? Set.of() : Set.copyOf(letGo.keySet());
        CombatEvaluator.Decision decision = CombatSnapshot.evaluate(context, ignored);
        if (decision.action() == CombatEvaluator.Action.IGNORE)
        {
            return;
        }
        LOGGER.info("Companion {} threat detected, interrupting: {}", context.companion().getId(), decision);
        skill = new CombatSkill(ignored);
        combat = AgentTask.single("handle threat: " + decision, AgentTask.PRIORITY_URGENT, TaskStep.once(skill));
        combat.onFinished(task -> context.companion().say("Combat over: " + task.outcome()));
        tasks.submit(combat);
    }
}
