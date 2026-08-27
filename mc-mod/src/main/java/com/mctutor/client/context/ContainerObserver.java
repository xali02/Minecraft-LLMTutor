package com.mctutor.client.context;

import com.mctutor.MCTutorMod;
import com.mctutor.client.context.blockentity.ContainerBlockEntityAdapter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Fills {@link ContextRegistries#containerObservations()} with what the player actually saw
 * inside a container GUI.
 *
 * <p>Contents arrive through the menu, not the block entity, and only after the screen is
 * already open, so the reading is taken when the screen <i>closes</i>. The position, however,
 * must be captured earlier: by closing time the player has usually looked elsewhere.
 *
 * <p>A menu carries no block position, so the attribution is a heuristic:
 * <ol>
 *   <li>remember the block the player last right-clicked;</li>
 *   <li>when a container screen opens shortly after, check that the remembered position really
 *       holds a {@link Container} whose size is consistent with the menu;</li>
 *   <li>on close, store the menu's container slots against that position.</li>
 * </ol>
 * Anything that fails a check is simply not recorded. A missing observation degrades to
 * {@code UNKNOWN}, whereas a wrong one would make the assistant answer about the wrong chest.
 *
 * <p><b>Threading:</b> client main thread only, like the cache it writes.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ContainerObserver
{
    /**
     * How long a right-click stays eligible to explain a newly opened screen. Opening costs one
     * server round trip; a second is generous while still rejecting unrelated screens.
     */
    private static final long INTERACT_WINDOW_TICKS = 20L;

    private static Interaction pendingInteraction;
    private static Binding binding;

    private ContainerObserver()
    {
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)
    {
        if (!(event.getEntity() instanceof LocalPlayer))
        {
            return;
        }

        Level level = event.getLevel();
        if (!level.isClientSide())
        {
            return;
        }

        pendingInteraction = new Interaction(
                level.dimension().location().toString(), event.getPos(), level.getGameTime());
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event)
    {
        binding = null;

        if (!(event.getScreen() instanceof AbstractContainerScreen<?> containerScreen))
        {
            return;
        }

        Interaction interaction = pendingInteraction;
        pendingInteraction = null;
        if (interaction == null)
        {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null)
        {
            return;
        }

        if (!interaction.dimension().equals(level.dimension().location().toString())
                || level.getGameTime() - interaction.gameTime() > INTERACT_WINDOW_TICKS)
        {
            return;
        }

        // Ender chests fail this deliberately: their block entity is not a Container, and their
        // contents belong to the player rather than the position.
        BlockEntity blockEntity = level.getBlockEntity(interaction.pos());
        if (!(blockEntity instanceof Container container))
        {
            return;
        }

        AbstractContainerMenu menu = containerScreen.getMenu();
        if (!sizesAreConsistent(container.getContainerSize(), countContainerSlots(menu, player.getInventory())))
        {
            return;
        }

        binding = new Binding(menu.containerId, interaction.dimension(), interaction.pos());
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event)
    {
        Binding active = binding;
        binding = null;
        if (active == null || !(event.getScreen() instanceof AbstractContainerScreen<?> containerScreen))
        {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null)
        {
            return;
        }

        AbstractContainerMenu menu = containerScreen.getMenu();
        if (menu.containerId != active.containerId())
        {
            return;
        }

        Inventory playerInventory = player.getInventory();
        List<InventoryEntry> contents = new ArrayList<>();
        int totalStacks = 0;
        for (Slot slot : menu.slots)
        {
            if (slot.container == playerInventory)
            {
                continue;
            }
            ItemStack stack = slot.getItem();
            if (stack.isEmpty())
            {
                continue;
            }
            totalStacks++;
            if (contents.size() >= ContainerBlockEntityAdapter.MAX_CONTENTS)
            {
                continue;
            }
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (itemId != null)
            {
                contents.add(new InventoryEntry(itemId.toString(), stack.getCount()));
            }
        }

        ContextRegistries.containerObservations().record(
                active.dimension(), active.pos(), contents, totalStacks, System.currentTimeMillis());
    }

    /** Block positions mean nothing in the next world, so nothing may survive a disconnect. */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event)
    {
        pendingInteraction = null;
        binding = null;
        ContextRegistries.containerObservations().clear();
    }

    /**
     * A double chest exposes twice the slots of either half's block entity, so an exact match is
     * too strict; a whole multiple is the loosest rule that still rejects mismatched blocks.
     */
    private static boolean sizesAreConsistent(int blockEntitySize, int menuSlots)
    {
        return blockEntitySize > 0
                && menuSlots >= blockEntitySize
                && menuSlots % blockEntitySize == 0;
    }

    private static int countContainerSlots(AbstractContainerMenu menu, Inventory playerInventory)
    {
        int count = 0;
        for (Slot slot : menu.slots)
        {
            if (slot.container != playerInventory)
            {
                count++;
            }
        }
        return count;
    }

    /** The last block the player right-clicked, as a candidate owner of the next menu. */
    private record Interaction(String dimension, BlockPos pos, long gameTime)
    {
    }

    /** An open menu that passed the checks and may be recorded when it closes. */
    private record Binding(int containerId, String dimension, BlockPos pos)
    {
    }
}
