package com.mctutor.agent.skill.explore;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.observe.TerrainRisk;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Explores outward for a block the companion cannot currently see. Visits waypoints on rings of
 * growing radius around the start (8 compass directions per ring), each snapped to a safe
 * standing spot near the current height, and runs a bounded local scan at each one. Stops when
 * the block is found (success; the position is in the message and {@link #found()}) or when the
 * distance budget is spent (NOT_FOUND).
 */
public final class ExploreSkill implements Skill
{
    private static final int RING_STEP = 12;
    private static final int[][] DIRECTIONS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

    private final Predicate<BlockState> target;
    private final String label;
    private final int maxDistance;
    private final int scanRadius;
    private final List<BlockPos> waypoints = new ArrayList<>();
    private int next;
    private MoveToSkill move;
    private BlockPos found;
    private int visited;

    public ExploreSkill(Predicate<BlockState> target, String label, int maxDistance, int scanRadius)
    {
        this.target = target;
        this.label = label;
        this.maxDistance = Math.max(RING_STEP, maxDistance);
        // Rings are RING_STEP apart; scanning at least 16 blocks makes neighbouring rings overlap.
        this.scanRadius = Math.max(16, scanRadius);
    }

    public Optional<BlockPos> found()
    {
        return Optional.ofNullable(found);
    }

    @Override public String name() { return "explore"; }
    @Override public String describe() { return "explore for " + label + " up to " + maxDistance + " blocks"; }
    @Override public int timeoutTicks() { return 20 * 60 * 5; }

    @Override
    public SkillResult start(AgentContext context)
    {
        BlockPos origin = context.companion().blockPosition();
        for (int ring = RING_STEP; ring <= maxDistance; ring += RING_STEP)
        {
            for (int[] dir : DIRECTIONS)
            {
                waypoints.add(origin.offset(dir[0] * ring, 0, dir[1] * ring));
            }
        }
        return scan(context).orElse(SkillResult.running());
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (move == null)
        {
            while (next < waypoints.size())
            {
                Optional<BlockPos> spot = standableNear(context, waypoints.get(next++));
                if (spot.isPresent())
                {
                    move = new MoveToSkill(spot.get(), 2.0, true, false);
                    SkillResult first = move.start(context);
                    if (!first.isTerminal())
                    {
                        return SkillResult.running();
                    }
                    move = null;
                    if (first.succeeded())
                    {
                        return scan(context).orElse(SkillResult.running());
                    }
                }
            }
            return SkillResult.failure(FailureReason.NOT_FOUND, "explored " + visited + " waypoint(s) up to "
                    + maxDistance + " blocks; no " + label + " found");
        }
        SkillResult moving = move.tick(context);
        if (!moving.isTerminal())
        {
            // Look while walking too, but only every second so scans stay cheap.
            return context.gameTime() % 20 == 0 ? scan(context).orElse(SkillResult.running()) : SkillResult.running();
        }
        move.stop(context);
        move = null;
        if (moving.succeeded())
        {
            visited++;
        }
        return scan(context).orElse(SkillResult.running());
    }

    private Optional<SkillResult> scan(AgentContext context)
    {
        Optional<BlockPos> hit = context.observer().findNearestBlock("explore:" + label, target, scanRadius);
        if (hit.isPresent())
        {
            found = hit.get();
            return Optional.of(SkillResult.success("found " + label + " at " + found.toShortString()));
        }
        return Optional.empty();
    }

    /** A safe standing spot in the column near {@code around}, within 8 blocks of its height. */
    static Optional<BlockPos> standableNear(AgentContext context, BlockPos around)
    {
        if (!context.level().isLoaded(around))
        {
            return Optional.empty();
        }
        for (int dy = 0; dy <= 8; dy++)
        {
            for (int sign : new int[]{1, -1})
            {
                BlockPos pos = around.above(dy * sign);
                if (isStandable(context, pos))
                {
                    return Optional.of(pos);
                }
            }
        }
        return Optional.empty();
    }

    static boolean isStandable(AgentContext context, BlockPos feet)
    {
        return context.level().getBlockState(feet).getCollisionShape(context.level(), feet).isEmpty()
                && context.level().getBlockState(feet.above()).getCollisionShape(context.level(), feet.above()).isEmpty()
                && context.level().getFluidState(feet).isEmpty()
                && TerrainRisk.dropBelow(context.level(), feet) == 0
                && TerrainRisk.assessStanding(context.level(), feet).level() == TerrainRisk.Level.SAFE;
    }

    @Override
    public void stop(AgentContext context)
    {
        if (move != null)
        {
            move.stop(context);
        }
    }
}
