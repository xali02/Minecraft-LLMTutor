package com.mctutor.client.context;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;

/**
 * Reads the current client-side game state and assembles {@link GameContext} POJOs.
 * This is the data-collection layer: Forge/Minecraft APIs in, plain records out.
 */
public final class ContextCollector
{
    private ContextCollector()
    {
    }

    /**
     * Collects a snapshot of the local player's current game context.
     *
     * @return assembled context, or {@code null} if the player/world is not available
     */
    public static GameContext collect()
    {
        // TODO: obtain Minecraft instance, validate player + level, delegate to helpers
        return null;
    }

    private static Position collectPosition(BlockPos blockPos)
    {
        // TODO: map BlockPos -> Position
        return null;
    }

    private static String collectDimensionId(Level level)
    {
        // TODO: level.dimension().location().toString()
        return null;
    }

    private static String collectBiomeId(Level level, BlockPos blockPos)
    {
        // TODO: resolve biome registry key at blockPos -> resource location string
        return null;
    }

    private static List<InventoryEntry> collectInventory(Inventory inventory)
    {
        // TODO: iterate non-empty stacks; BuiltInRegistries.ITEM.getKey(item)
        return new ArrayList<>();
    }

    private static List<ModEntry> collectMods()
    {
        // TODO: ModList.get().getMods() -> id + version
        return new ArrayList<>();
    }
}
