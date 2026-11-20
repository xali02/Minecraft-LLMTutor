package com.mctutor.agent.skill.block;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Harvests fully grown crops (wheat, carrots, potatoes, beetroot and modded crops built on
 * {@link CropBlock}, such as Farmer's Delight's) around where it starts, collects the drops and
 * replants each spot with the crop's own seed when it has one.
 */
public final class HarvestCropsSkill implements Skill
{
    private static final double REACH = 4.0;

    private final int radius;
    private final int max;
    private final boolean replant;
    private final Set<BlockPos> tried = new HashSet<>();
    private BlockPos origin;
    private BlockPos target;
    private Skill sub;
    private boolean collecting;
    private int harvested;
    private int replanted;
    private Block lastCrop;
    private String replantProblem;
    private boolean swept;

    public HarvestCropsSkill(int radius, int max, boolean replant)
    {
        this.radius = radius;
        this.max = max;
        this.replant = replant;
    }

    @Override public String name() { return "harvest_crops"; }
    @Override public String describe() { return "harvest up to " + max + " grown crops within " + radius; }
    @Override public int timeoutTicks() { return 20 * 120; }

    @Override
    public SkillResult start(AgentContext context)
    {
        origin = context.companion().blockPosition();
        return next(context).isPresent() ? SkillResult.running()
                : SkillResult.failure(FailureReason.NOT_FOUND, "no fully grown crops within " + radius + " blocks");
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (sub != null)
        {
            SkillResult result = sub.tick(context);
            if (!result.isTerminal())
            {
                return SkillResult.running();
            }
            sub.stop(context);
            sub = null;
            if (collecting)
            {
                collecting = false;
                replant(context);
                target = null;
            }
            else if (target != null && !result.succeeded() && !inReach(context))
            {
                target = null; // unreachable: skip this crop
            }
        }
        if (target == null)
        {
            Optional<BlockPos> next = harvested >= max ? Optional.empty() : next(context);
            if (next.isEmpty())
            {
                if (harvested == 0)
                {
                    return SkillResult.failure(FailureReason.NOT_FOUND, "no reachable grown crops");
                }
                if (!swept)
                {
                    // Drops can roll past the per-crop pickup; one last sweep around the field.
                    swept = true;
                    sub = new CollectItemsSkill(radius + 2.0, item -> item.blockPosition().closerThan(origin, radius + 2.0), 100);
                    if (!sub.start(context).isTerminal())
                    {
                        return SkillResult.running();
                    }
                    sub = null;
                }
                return done();
            }
            target = next.get();
            tried.add(target);
        }
        if (!inReach(context))
        {
            sub = MoveToSkill.toBlock(target);
            SkillResult first = sub.start(context);
            if (first.isTerminal())
            {
                sub = null;
                if (!first.succeeded())
                {
                    target = null;
                }
            }
            return SkillResult.running();
        }
        BlockState state = context.level().getBlockState(target);
        if (!(state.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(state))
        {
            target = null;
            return SkillResult.running();
        }
        context.companion().getLookControl().setLookAt(Vec3.atCenterOf(target));
        context.companion().swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        lastCrop = crop;
        context.level().destroyBlock(target, true, context.companion());
        harvested++;
        collecting = true;
        sub = new CollectItemsSkill(3.0, item -> item.blockPosition().closerThan(target, 3.0), 40);
        SkillResult first = sub.start(context);
        if (first.isTerminal())
        {
            sub = null;
            collecting = false;
            replant(context);
            target = null;
        }
        return SkillResult.running();
    }

    @Override
    public void stop(AgentContext context)
    {
        if (sub != null)
        {
            sub.stop(context);
        }
    }

    private SkillResult done()
    {
        return SkillResult.success("harvested " + harvested + " crops" + (replant ? ", replanted " + replanted
                + (replantProblem == null || replanted == harvested ? "" : " (" + replantProblem + ")") : ""));
    }

    private boolean inReach(AgentContext context)
    {
        return context.companion().getEyePosition().distanceToSqr(Vec3.atCenterOf(target)) <= REACH * REACH;
    }

    private void replant(AgentContext context)
    {
        if (!replant || target == null)
        {
            return;
        }
        if (!context.level().getBlockState(target).isAir())
        {
            replantProblem = "spot not empty: " + MineBlockSkill.blockId(context.level().getBlockState(target));
            return;
        }
        if (!context.level().getBlockState(target.below()).is(Blocks.FARMLAND))
        {
            replantProblem = "no farmland under the crop (" + MineBlockSkill.blockId(context.level().getBlockState(target.below())) + ")";
            return;
        }
        replantProblem = "no seeds that can grow here";
        // Prefer the seed of the crop that grew here; otherwise any seed that survives on this farmland.
        for (int pass = 0; pass < 2; pass++)
        {
            for (int i = 0; i < context.companion().backpack().getContainerSize(); i++)
            {
                ItemStack stack = context.companion().backpack().getItem(i);
                if (stack.getItem() instanceof BlockItem seed && seed.getBlock() instanceof CropBlock crop
                        && (pass == 1 || crop == lastCrop))
                {
                    if (!crop.defaultBlockState().canSurvive(context.level(), target))
                    {
                        replantProblem = "too dark or unsuitable for " + MineBlockSkill.blockId(crop.defaultBlockState());
                        continue;
                    }
                    context.level().setBlock(target, crop.defaultBlockState(), Block.UPDATE_ALL);
                    stack.shrink(1);
                    context.companion().backpack().setChanged();
                    replanted++;
                    return;
                }
            }
        }
    }

    private Optional<BlockPos> next(AgentContext context)
    {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, -2, -radius), origin.offset(radius, 2, radius)))
        {
            BlockState state = context.level().getBlockState(pos);
            if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state) && !tried.contains(pos))
            {
                double d = pos.distSqr(context.companion().blockPosition());
                if (d < bestDistance)
                {
                    bestDistance = d;
                    best = pos.immutable();
                }
            }
        }
        return Optional.ofNullable(best);
    }
}
