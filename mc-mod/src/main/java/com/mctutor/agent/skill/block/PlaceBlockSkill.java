package com.mctutor.agent.skill.block;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Places one block from the backpack. Checks that the target cell is replaceable, that the block
 * would be supported (a solid neighbour), and that no entity is in the way; consumes exactly one
 * item and verifies the resulting block state in the world.
 */
public final class PlaceBlockSkill implements Skill
{
    private static final double REACH = 4.5;

    private final BlockPos pos;
    private final BlockState desired;
    private final boolean requireSupport;
    private MoveToSkill approach;
    private boolean approachStarted;

    public PlaceBlockSkill(BlockPos pos, BlockState desired, boolean requireSupport)
    {
        this.pos = pos.immutable();
        this.desired = desired;
        this.requireSupport = requireSupport;
    }

    public BlockPos pos()
    {
        return pos;
    }

    public BlockState desired()
    {
        return desired;
    }

    @Override public String name() { return "place_block"; }
    @Override public String describe() { return "place_block " + MineBlockSkill.blockId(desired) + " at " + pos.toShortString(); }
    @Override public int timeoutTicks() { return 20 * 30; }

    @Override
    public SkillResult start(AgentContext context)
    {
        if (context.level().getBlockState(pos).equals(desired))
        {
            return SkillResult.success("already placed");
        }
        Item item = desired.getBlock().asItem();
        if (!(item instanceof BlockItem))
        {
            return SkillResult.failure(FailureReason.UNSUPPORTED, MineBlockSkill.blockId(desired) + " has no placeable item");
        }
        if (context.companion().backpack().countItem(item) == 0 && !context.companion().mainHand().is(item))
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "no " + InventoryOps.itemId(item) + " to place");
        }
        if (!context.level().getBlockState(pos).canBeReplaced())
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, pos.toShortString() + " is occupied by "
                    + MineBlockSkill.blockId(context.level().getBlockState(pos)));
        }
        if (requireSupport && !hasSupport(context))
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, "nothing to attach to at " + pos.toShortString());
        }
        // Walk to the column at our own height: blocks above head height (roofs) are reached from below.
        approach = new MoveToSkill(new BlockPos(pos.getX(), Math.min(pos.getY(), context.companion().getBlockY()), pos.getZ()), 3.0, false);
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (context.companion().getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > REACH * REACH)
        {
            if (!approachStarted)
            {
                approachStarted = true;
                SkillResult first = approach.start(context);
                if (first.isTerminal() && !first.succeeded())
                {
                    return first;
                }
            }
            SkillResult moving = approach.tick(context);
            return moving.isTerminal() && !moving.succeeded() ? moving : SkillResult.running();
        }
        approach.stop(context);
        if (!context.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new AABB(pos)).isEmpty())
        {
            // Step out of our own way if we stand in the cell; others get a short wait.
            if (context.companion().getBoundingBox().intersects(new AABB(pos)))
            {
                context.companion().getNavigation().moveTo(pos.getX() + 2.5, pos.getY(), pos.getZ() + 0.5, 1.0);
            }
            return SkillResult.running();
        }
        Item item = desired.getBlock().asItem();
        ItemStack taken = context.companion().mainHand().is(item)
                ? context.companion().mainHand().split(1)
                : InventoryOps.take(context.companion().backpack(), item, 1);
        if (taken.isEmpty())
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "ran out of " + InventoryOps.itemId(item));
        }
        context.companion().swing(InteractionHand.MAIN_HAND);
        context.level().setBlock(pos, desired, Block.UPDATE_ALL);
        if (desired.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                && desired.getValue(net.minecraft.world.level.block.DoorBlock.HALF)
                == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                && context.level().getBlockState(pos.above()).canBeReplaced())
        {
            // A door item places both halves.
            context.level().setBlock(pos.above(), desired.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        }
        BlockState placed = context.level().getBlockState(pos);
        if (!placed.is(desired.getBlock()))
        {
            context.companion().backpack().addItem(taken);
            return SkillResult.failure(FailureReason.VERIFICATION_FAILED, "block did not stay: found "
                    + MineBlockSkill.blockId(placed));
        }
        placed.getBlock().setPlacedBy(context.level(), pos, placed, context.companion(), taken);
        return SkillResult.success("placed " + MineBlockSkill.blockId(placed) + " at " + pos.toShortString());
    }

    private boolean hasSupport(AgentContext context)
    {
        for (Direction side : Direction.values())
        {
            BlockPos neighbour = pos.relative(side);
            BlockState state = context.level().getBlockState(neighbour);
            if (!state.isAir() && state.getFluidState().isEmpty())
            {
                return true;
            }
        }
        return false;
    }

    @Override
    public void stop(AgentContext context)
    {
        if (approach != null)
        {
            approach.stop(context);
        }
    }
}
