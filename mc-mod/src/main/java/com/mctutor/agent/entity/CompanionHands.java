package com.mctutor.agent.entity;

import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The companion's player identity. The companion walks as a mob, but block interactions go
 * through a Forge {@link FakePlayer} standing where the companion stands and holding the
 * companion's main-hand item, so blocks (vanilla and modded) react as they would to a player's
 * right-click: levers, buttons, composters, machines that take an item, crops harvested by hand.
 *
 * <p>The fake player is per companion (its id is derived from the companion's) and owns nothing
 * between calls: the held stack is handed back and anything the block gave is moved into the
 * backpack, with overflow dropped at the companion's feet.
 */
public final class CompanionHands
{
    private CompanionHands()
    {
    }

    /** The fake player for a companion, placed at the companion with its item in hand. */
    public static FakePlayer of(CompanionEntity companion)
    {
        UUID id = UUID.nameUUIDFromBytes(("mctutor-hands:" + companion.getUUID()).getBytes(StandardCharsets.UTF_8));
        FakePlayer player = FakePlayerFactory.get(companion.serverLevel(), new GameProfile(id, "mctutor_hands"));
        player.moveTo(companion.getX(), companion.getY(), companion.getZ(), companion.getYRot(), companion.getXRot());
        player.setYHeadRot(companion.getYHeadRot());
        return player;
    }

    /** Right-clicks a block face with the main-hand item, as a player would. */
    public static InteractionResult useBlock(CompanionEntity companion, BlockPos pos, Direction face)
    {
        FakePlayer player = of(companion);
        lookAt(companion, player, Vec3.atCenterOf(pos));
        player.setItemInHand(InteractionHand.MAIN_HAND, companion.mainHand());
        companion.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        try
        {
            Vec3 hit = Vec3.atCenterOf(pos).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            BlockHitResult target = new BlockHitResult(hit, face, pos, false);
            InteractionResult result = player.gameMode.useItemOn(player, companion.level(), player.getMainHandItem(),
                    InteractionHand.MAIN_HAND, target);
            companion.swing(InteractionHand.MAIN_HAND);
            return result;
        }
        finally
        {
            giveBack(companion, player);
        }
    }

    /** Returns the held item to the companion and empties the fake player into the backpack. */
    private static void giveBack(CompanionEntity companion, FakePlayer player)
    {
        if (player.containerMenu != player.inventoryMenu)
        {
            player.closeContainer();
        }
        companion.setItemInHand(InteractionHand.MAIN_HAND, player.getMainHandItem());
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++)
        {
            ItemStack stack = inventory.removeItemNoUpdate(i);
            if (stack.isEmpty())
            {
                continue;
            }
            ItemStack rest = InventoryOps.insert(companion.backpack(), stack);
            if (!rest.isEmpty())
            {
                companion.level().addFreshEntity(new ItemEntity(companion.level(), companion.getX(), companion.getY() + 0.5,
                        companion.getZ(), rest));
            }
        }
    }

    private static void lookAt(CompanionEntity companion, FakePlayer player, Vec3 target)
    {
        companion.getLookControl().setLookAt(target);
        Vec3 eye = player.getEyePosition();
        Vec3 d = target.subtract(eye);
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        player.setYRot((float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0));
        player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, flat)));
    }
}
