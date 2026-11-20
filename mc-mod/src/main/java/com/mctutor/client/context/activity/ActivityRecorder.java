package com.mctutor.client.context.activity;

import com.mctutor.MCTutorMod;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Forge event entry point that appends local-player activities to {@link #log()}.
 * Block breaks, kills, and crafts fire on the logical server in integrated
 * single-player, so handlers accept {@link ServerPlayer} as well as {@link LocalPlayer}.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ActivityRecorder
{
    private static final ActivityLog LOG = new ActivityLog();

    private ActivityRecorder()
    {
    }

    public static ActivityLog log()
    {
        return LOG;
    }

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event)
    {
        if (event.getLevel().isClientSide() || !shouldTrack(event.getPlayer()))
        {
            return;
        }

        BlockState state = event.getState();
        ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (blockId == null)
        {
            return;
        }

        LOG.append(ActivityEvent.now(ActivityType.MINE_BLOCK, blockId.toString(), ""));
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event)
    {
        if (event.getEntity().level().isClientSide())
        {
            return;
        }

        LivingEntity victim = event.getEntity();

        if (victim instanceof Player player && shouldTrack(player))
        {
            String detail = event.getSource().getMsgId();
            LOG.append(ActivityEvent.now(ActivityType.DEATH, "player", detail));
            return;
        }

        Entity killer = event.getSource().getEntity();
        if (!(killer instanceof Player player) || !shouldTrack(player))
        {
            return;
        }

        ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(victim.getType());
        if (entityId == null)
        {
            return;
        }

        LOG.append(ActivityEvent.now(ActivityType.KILL_ENTITY, entityId.toString(), ""));
    }

    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event)
    {
        if (event.getEntity().level().isClientSide() || !shouldTrack(event.getEntity()))
        {
            return;
        }

        ItemStack crafted = event.getCrafting();
        if (crafted.isEmpty())
        {
            return;
        }

        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(crafted.getItem());
        if (itemId == null)
        {
            return;
        }

        LOG.append(ActivityEvent.now(ActivityType.CRAFT_ITEM, itemId.toString(), "x" + crafted.getCount()));
    }

    /** Right-clicking a block (main hand only, so one click is one event). */
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)
    {
        if (event.getLevel().isClientSide() || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !shouldTrack(event.getEntity()))
        {
            return;
        }
        ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(event.getLevel().getBlockState(event.getPos()).getBlock());
        if (blockId != null)
        {
            LOG.append(ActivityEvent.now(ActivityType.USE_BLOCK, blockId.toString(), ""));
        }
    }

    @SubscribeEvent
    public static void onDimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event)
    {
        if (event.getEntity().level().isClientSide() || !shouldTrack(event.getEntity()))
        {
            return;
        }

        String toDimension = event.getTo().location().toString();
        String fromDimension = event.getFrom().location().toString();
        LOG.append(ActivityEvent.now(ActivityType.CHANGE_DIMENSION, toDimension, fromDimension));
    }

    /**
     * Returns true for the local human player. Integrated single-player fires
     * gameplay events with {@link ServerPlayer}; pure client events use {@link LocalPlayer}.
     */
    private static boolean shouldTrack(Player player)
    {
        if (player instanceof LocalPlayer)
        {
            return true;
        }

        if (player instanceof ServerPlayer serverPlayer)
        {
            return !serverPlayer.server.isDedicatedServer();
        }

        return false;
    }
}
