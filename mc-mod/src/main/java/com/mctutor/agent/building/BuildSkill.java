package com.mctutor.agent.building;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.PlaceBlockSkill;
import com.mctutor.agent.skill.inventory.InventoryOps;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * BuildFromBlueprint / RepairStructure. Checks materials first (failing with the exact shortfall
 * rather than building half a house), then places every block that does not already match, in
 * blueprint order (floor and walls bottom-up, roof, then fittings), using {@link PlaceBlockSkill}
 * so each placement is checked for support and verified. Blocks that fail are retried in a second
 * pass; the result is decided by inspecting the finished structure, not by counting attempts.
 */
public final class BuildSkill implements Skill
{
    private static final int PASSES = 2;

    private final Blueprint blueprint;
    private final BlockPos origin;
    private final boolean repair;
    private final Deque<Blueprint.Placement> queue = new ArrayDeque<>();
    private final Deque<Blueprint.Placement> retry = new ArrayDeque<>();
    private PlaceBlockSkill current;
    private Blueprint.Placement currentPlacement;
    private int pass = 1;
    private int placed;
    private String lastProblem = "";

    public BuildSkill(Blueprint blueprint, BlockPos origin, boolean repair)
    {
        this.blueprint = blueprint;
        this.origin = origin.immutable();
        this.repair = repair;
    }

    @Override public String name() { return repair ? "repair_structure" : "build_structure"; }
    @Override public String describe() { return name() + " " + blueprint.name() + " at " + origin.toShortString(); }
    @Override public int timeoutTicks() { return 20 * 60 * 8; }

    @Override
    public SkillResult start(AgentContext context)
    {
        StructureInspector.Report before = StructureInspector.inspect(context.level(), blueprint, origin);
        if (before.complete())
        {
            return SkillResult.success("structure already complete: " + before);
        }
        Map<Item, Integer> needed = new LinkedHashMap<>();
        for (StructureInspector.Mismatch wrong : before.mismatches())
        {
            if (!Blueprint.isUpperDoorHalf(wrong.expected()))
            {
                needed.merge(wrong.expected().getBlock().asItem(), 1, Integer::sum);
            }
            if (!wrong.actual().isAir() && !wrong.actual().canBeReplaced())
            {
                return SkillResult.failure(FailureReason.INVALID_TARGET, "site is obstructed at " + wrong.pos().toShortString()
                        + " by " + wrong.actual().getBlock().getName().getString());
            }
        }
        StringBuilder missing = new StringBuilder();
        needed.forEach((item, n) ->
        {
            int have = context.companion().countItem(item);
            if (have < n)
            {
                missing.append(n - have).append("x ").append(InventoryOps.itemId(item)).append(", ");
            }
        });
        if (missing.length() > 0)
        {
            missing.setLength(missing.length() - 2);
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "need " + missing + " more to build " + blueprint.name());
        }
        for (Blueprint.Placement placement : blueprint.placements())
        {
            if (!Blueprint.isUpperDoorHalf(placement.state()))
            {
                queue.add(placement);
            }
        }
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (current != null)
        {
            SkillResult result = current.tick(context);
            if (!result.isTerminal())
            {
                return SkillResult.running();
            }
            current.stop(context);
            current = null;
            if (result.succeeded())
            {
                placed++;
            }
            else
            {
                lastProblem = result.toString();
                retry.add(currentPlacement);
            }
            return SkillResult.running();
        }
        Blueprint.Placement next = queue.poll();
        if (next == null)
        {
            if (!retry.isEmpty() && pass < PASSES)
            {
                pass++;
                queue.addAll(retry);
                retry.clear();
                return SkillResult.running();
            }
            StructureInspector.Report report = StructureInspector.inspect(context.level(), blueprint, origin);
            return report.complete()
                    ? SkillResult.success((repair ? "repaired " : "built ") + blueprint.name() + ": " + report + "; placed " + placed)
                    : SkillResult.failure(FailureReason.VERIFICATION_FAILED, "structure incomplete: " + report
                            + (lastProblem.isEmpty() ? "" : "; last problem: " + lastProblem));
        }
        BlockPos pos = origin.offset(next.offset());
        if (StructureInspector.matches(next.state(), context.level().getBlockState(pos)))
        {
            return SkillResult.running();
        }
        currentPlacement = next;
        current = new PlaceBlockSkill(pos, next.state(), true);
        SkillResult first = current.start(context);
        if (first.isTerminal())
        {
            current = null;
            if (first.succeeded())
            {
                placed++;
            }
            else
            {
                lastProblem = first.toString();
                retry.add(next);
            }
        }
        return SkillResult.running();
    }

    @Override
    public void stop(AgentContext context)
    {
        if (current != null)
        {
            current.stop(context);
        }
    }
}
