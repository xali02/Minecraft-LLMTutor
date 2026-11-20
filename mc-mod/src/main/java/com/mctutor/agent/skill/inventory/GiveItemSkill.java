package com.mctutor.agent.skill.inventory;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.movement.FollowEntitySkill;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Walks to a player and hands over items from the backpack (and hand), straight into the
 * player's inventory; what does not fit is dropped at the player's feet.
 */
public final class GiveItemSkill implements Skill
{
    private static final double HAND_OVER_DISTANCE = 2.5;

    private final Player player;
    private final Item item;
    private final int count;
    private final FollowEntitySkill approach;

    public GiveItemSkill(Player player, Item item, int count)
    {
        this.player = player;
        this.item = item;
        this.count = count;
        this.approach = new FollowEntitySkill(player, HAND_OVER_DISTANCE, true);
    }

    @Override public String name() { return "give_item"; }
    @Override public String describe() { return "give " + count + "x " + InventoryOps.itemId(item) + " to " + player.getName().getString(); }
    @Override public int timeoutTicks() { return 20 * 60; }

    @Override
    public SkillResult start(AgentContext context)
    {
        if (context.companion().countItem(item) == 0)
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "no " + InventoryOps.itemId(item) + " to give");
        }
        SkillResult first = approach.start(context);
        return first.isTerminal() && !first.succeeded() ? first : SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (context.companion().distanceTo(player) > HAND_OVER_DISTANCE + 0.5 || player.level() != context.level())
        {
            SkillResult moving = approach.tick(context);
            return moving.isTerminal() && !moving.succeeded() ? moving : SkillResult.running();
        }
        approach.stop(context);
        int wanted = Math.min(count, context.companion().countItem(item));
        ItemStack given = InventoryOps.take(context.companion().backpack(), item, wanted);
        if (given.getCount() < wanted && context.companion().mainHand().is(item))
        {
            ItemStack fromHand = context.companion().mainHand().split(wanted - given.getCount());
            if (given.isEmpty())
            {
                given = fromHand;
            }
            else
            {
                given.grow(fromHand.getCount());
            }
        }
        int handed = given.getCount();
        context.companion().getLookControl().setLookAt(player);
        context.companion().swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        while (!given.isEmpty())
        {
            ItemStack part = given.split(Math.min(given.getCount(), given.getMaxStackSize()));
            if (!player.getInventory().add(part) && !part.isEmpty())
            {
                ItemEntity drop = new ItemEntity(context.level(), player.getX(), player.getY() + 0.3, player.getZ(), part);
                drop.setPickUpDelay(0);
                context.level().addFreshEntity(drop);
            }
        }
        context.companion().backpack().setChanged();
        return handed >= count
                ? SkillResult.success("gave " + handed + "x " + InventoryOps.itemId(item))
                : SkillResult.success("gave all " + handed + "x " + InventoryOps.itemId(item) + " it had (asked for " + count + ")");
    }

    @Override
    public void stop(AgentContext context)
    {
        approach.stop(context);
    }
}
