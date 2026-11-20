package com.mctutor.agent.navigation;

import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Opens hand-openable doors and fence gates on the companion's way and closes the ones it opened
 * once it is through, so houses and pens stay shut. Iron doors are never touched.
 */
public final class DoorHelper
{
    /** Opens a door when the companion's feet are this close to its centre. */
    private static final double OPEN_REACH = 2.3;
    /** Closes a door it opened once the companion is this far past it. */
    private static final double CLOSE_DISTANCE = 2.6;

    private final Set<BlockPos> opened = new LinkedHashSet<>();

    /** Opens doors on the next few nodes of the active path, and closes the ones left behind. */
    public void tick(CompanionEntity companion, Path path)
    {
        if (path != null && !path.isDone())
        {
            int next = path.getNextNodeIndex();
            for (int i = Math.max(0, next - 1); i < Math.min(path.getNodeCount(), next + 2); i++)
            {
                BlockPos node = path.getNodePos(i);
                openNear(companion, node);
                openNear(companion, node.above());
            }
        }
        closeBehind(companion, false);
    }

    /** Opens the door or gate at {@code pos} if it is closed, openable by hand and within reach. */
    public boolean openNear(CompanionEntity companion, BlockPos pos)
    {
        Level level = companion.level();
        BlockState state = level.getBlockState(pos);
        if (!isClosedOpenable(state)
                || companion.position().distanceTo(Vec3.atBottomCenterOf(pos)) > OPEN_REACH)
        {
            return false;
        }
        BlockPos key = lowerHalf(state, pos);
        setOpen(companion, key, true);
        opened.add(key);
        return true;
    }

    /** Closes doors it opened that the companion is clear of; {@code all} closes every clear one regardless of distance. */
    public void closeBehind(CompanionEntity companion, boolean all)
    {
        if (opened.isEmpty())
        {
            return;
        }
        List<BlockPos> done = new ArrayList<>();
        for (BlockPos pos : opened)
        {
            BlockState state = companion.level().getBlockState(pos);
            if (!(state.getBlock() instanceof DoorBlock) && !(state.getBlock() instanceof FenceGateBlock))
            {
                done.add(pos); // broken or replaced
                continue;
            }
            double distance = companion.position().distanceTo(Vec3.atBottomCenterOf(pos));
            boolean inside = companion.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos).expandTowards(0, 1, 0));
            if (!inside && (all ? distance > 1.2 : distance > CLOSE_DISTANCE))
            {
                setOpen(companion, pos, false);
                done.add(pos);
            }
        }
        done.forEach(opened::remove);
    }

    /** Called when movement ends: shuts what can be shut, forgets the rest. */
    public void release(CompanionEntity companion)
    {
        closeBehind(companion, true);
        opened.clear();
    }

    public static boolean isClosedOpenable(BlockState state)
    {
        if (state.getBlock() instanceof DoorBlock door)
        {
            return door.type().canOpenByHand() && !state.getValue(DoorBlock.OPEN);
        }
        return state.getBlock() instanceof FenceGateBlock && !state.getValue(FenceGateBlock.OPEN);
    }

    private static BlockPos lowerHalf(BlockState state, BlockPos pos)
    {
        if (state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER)
        {
            return pos.below().immutable();
        }
        return pos.immutable();
    }

    private static void setOpen(CompanionEntity companion, BlockPos pos, boolean open)
    {
        Level level = companion.level();
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof DoorBlock door)
        {
            door.setOpen(companion, level, state, pos, open);
        }
        else if (state.getBlock() instanceof FenceGateBlock && state.getValue(FenceGateBlock.OPEN) != open)
        {
            level.setBlock(pos, state.setValue(FenceGateBlock.OPEN, open), 10);
            level.playSound(null, pos, open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS,
                    1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
            level.gameEvent(companion, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        }
    }
}
