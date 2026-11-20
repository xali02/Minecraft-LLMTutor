package com.mctutor.agent.skill.block;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Mines one block and collects its drops. Phases: approach, equip the best tool, break over time
 * at the real break speed, then pick up the drops. Success requires the block to be gone and the
 * expected drop items to have arrived in the inventory (measured as a count delta).
 */
public final class MineBlockSkill implements Skill
{
    private static final double REACH = 4.5;
    private static final int COLLECT_TICKS = 100;

    private enum Phase { APPROACH, BREAK, COLLECT }

    private final BlockPos pos;
    private Phase phase = Phase.APPROACH;
    private MoveToSkill approach;
    private boolean approachStarted;
    private BlockState target;
    private float progress;
    private int collectTicks;
    private final Map<Item, Integer> expected = new HashMap<>();
    private final Map<Item, Integer> before = new HashMap<>();
    private MoveToSkill toDrop;

    public MineBlockSkill(BlockPos pos)
    {
        this.pos = pos.immutable();
    }

    /** True once the block has been broken, even if collecting its drops was interrupted. */
    public boolean broken()
    {
        return phase == Phase.COLLECT;
    }

    public BlockPos pos()
    {
        return pos;
    }

    /** The block as it was when mining started (null before {@link #start}). */
    public BlockState targetState()
    {
        return target;
    }

    @Override public String name() { return "mine_block"; }

    @Override
    public String describe()
    {
        return "mine_block " + pos.toShortString();
    }

    @Override public int timeoutTicks() { return 20 * 60; }

    @Override
    public SkillResult start(AgentContext context)
    {
        target = context.level().getBlockState(pos);
        if (target.isAir() || !target.getFluidState().isEmpty() && target.getCollisionShape(context.level(), pos).isEmpty())
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, "nothing to mine at " + pos.toShortString());
        }
        java.util.Optional<String> guard = com.mctutor.agent.adapter.AdapterRegistry.protectedBy(target);
        if (guard.isPresent())
        {
            return SkillResult.failure(FailureReason.CANNOT_HARVEST, blockId(target) + " is protected by adapter " + guard.get());
        }
        if (MiningRules.isUnbreakable(target, context.level(), pos))
        {
            return SkillResult.failure(FailureReason.CANNOT_HARVEST, blockId(target) + " is unbreakable");
        }
        ItemStack tool = MiningRules.bestTool(context.companion(), target).orElse(ItemStack.EMPTY);
        if (!MiningRules.canHarvest(target, tool))
        {
            return SkillResult.failure(FailureReason.WRONG_TOOL, blockId(target) + " needs a better tool than "
                    + (tool.isEmpty() ? "bare hands" : InventoryOps.itemId(tool.getItem())));
        }
        if (!tool.isEmpty() && !InventoryOps.equipStack(context.companion(), tool))
        {
            return SkillResult.failure(FailureReason.VERIFICATION_FAILED, "could not equip the tool");
        }
        if (context.companion().freeSlots() == 0)
        {
            return SkillResult.failure(FailureReason.INVENTORY_FULL, "backpack is full");
        }
        approach = MoveToSkill.toBlock(pos);
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        CompanionEntity companion = context.companion();
        if (!context.level().getBlockState(pos).is(target.getBlock()) && phase != Phase.COLLECT)
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, "block changed before it was mined");
        }
        switch (phase)
        {
            case APPROACH ->
            {
                if (inReach(companion))
                {
                    approach.stop(context);
                    phase = Phase.BREAK;
                    return SkillResult.running();
                }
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
                if (moving.isTerminal() && !moving.succeeded() && !inReach(companion))
                {
                    return moving;
                }
                return SkillResult.running();
            }
            case BREAK ->
            {
                companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
                ItemStack tool = companion.mainHand();
                progress += MiningRules.progressPerTick(target, context.level(), pos, tool);
                context.level().destroyBlockProgress(companion.getId(), pos, Math.min(9, (int) (progress * 10)));
                if (progress < 1.0F)
                {
                    if (context.gameTime() % 5 == 0)
                    {
                        companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                    return SkillResult.running();
                }
                return breakNow(context, tool);
            }
            default ->
            {
                return collect(context);
            }
        }
    }

    private SkillResult breakNow(AgentContext context, ItemStack tool)
    {
        CompanionEntity companion = context.companion();
        BlockEntity blockEntity = context.level().getBlockEntity(pos);
        List<ItemStack> drops = Block.getDrops(target, context.level(), pos, blockEntity, companion, tool);
        drops.forEach(drop -> expected.merge(drop.getItem(), drop.getCount(), Integer::sum));
        expected.keySet().forEach(item -> before.put(item, companion.countItem(item)));
        // Drop exactly the stacks counted above: rolling the loot table a second time (dropResources)
        // could drop different counts of random drops such as seeds, and the check below would fail.
        drops.forEach(drop -> Block.popResource(context.level(), pos, drop));
        target.spawnAfterBreak(context.level(), pos, tool, true);
        context.level().destroyBlock(pos, false, companion);
        context.level().destroyBlockProgress(companion.getId(), pos, -1);
        if (tool.isDamageableItem())
        {
            tool.hurtAndBreak(1, companion, owner -> owner.broadcastBreakEvent(EquipmentSlot.MAINHAND));
        }
        if (!context.level().getBlockState(pos).isAir() && context.level().getBlockState(pos).is(target.getBlock()))
        {
            return SkillResult.failure(FailureReason.VERIFICATION_FAILED, "block is still present after breaking");
        }
        phase = Phase.COLLECT;
        return expected.isEmpty() ? SkillResult.success("mined " + blockId(target) + " (it drops nothing)")
                : SkillResult.running();
    }

    private SkillResult collect(AgentContext context)
    {
        CompanionEntity companion = context.companion();
        if (allCollected(companion))
        {
            return SkillResult.success("mined " + blockId(target) + ", collected " + collectedText(companion));
        }
        if (++collectTicks > COLLECT_TICKS)
        {
            return SkillResult.failure(collectedAny(companion) || companion.freeSlots() > 0
                    ? FailureReason.VERIFICATION_FAILED : FailureReason.INVENTORY_FULL,
                    "mined " + blockId(target) + " but drops were not all collected (" + collectedText(companion) + "; companion at "
                            + companion.blockPosition().toShortString() + (companion.onGround() ? "" : " airborne") + ", items at "
                            + context.level().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4)).stream()
                                    .map(i -> i.blockPosition().toShortString() + (i.hasPickUpDelay() ? " (delay)" : "")).toList() + ")");
        }
        List<ItemEntity> items = context.level().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3),
                item -> expected.containsKey(item.getItem().getItem()));
        if (!items.isEmpty() && (toDrop == null || context.gameTime() % 20 == 0))
        {
            toDrop = new MoveToSkill(items.get(0).blockPosition(), 0.6, false);
            toDrop.start(context);
        }
        if (toDrop != null)
        {
            toDrop.tick(context);
        }
        return SkillResult.running();
    }

    private boolean allCollected(CompanionEntity companion)
    {
        return expected.entrySet().stream()
                .allMatch(e -> companion.countItem(e.getKey()) - before.get(e.getKey()) >= e.getValue());
    }

    private boolean collectedAny(CompanionEntity companion)
    {
        return expected.keySet().stream().anyMatch(item -> companion.countItem(item) > before.get(item));
    }

    private String collectedText(CompanionEntity companion)
    {
        StringBuilder out = new StringBuilder();
        expected.forEach((item, n) -> out.append(Math.max(0, companion.countItem(item) - before.get(item)))
                .append('/').append(n).append(' ').append(InventoryOps.itemId(item)).append(' '));
        return out.toString().trim();
    }

    private boolean inReach(CompanionEntity companion)
    {
        return companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= REACH * REACH;
    }

    /** Items this skill has verified arriving in the inventory so far. */
    public Map<Item, Integer> collected(CompanionEntity companion)
    {
        Map<Item, Integer> out = new HashMap<>();
        before.forEach((item, n) -> out.put(item, Math.max(0, companion.countItem(item) - n)));
        return out;
    }

    @Override
    public void stop(AgentContext context)
    {
        context.level().destroyBlockProgress(context.companion().getId(), pos, -1);
        if (approach != null)
        {
            approach.stop(context);
        }
        if (toDrop != null)
        {
            toDrop.stop(context);
        }
    }

    static String blockId(BlockState state)
    {
        return net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(state.getBlock()).toString();
    }
}
