package com.mctutor.client.context;

import com.mctutor.client.context.activity.ActivityRecorder;
import com.mctutor.client.context.activity.ActivitySummary;
import com.mctutor.client.context.activity.ActivitySummarizer;
import com.mctutor.client.context.advancement.AdvancementCollector;
import com.mctutor.client.context.blockentity.BlockEntityScanner;
import com.mctutor.client.context.blockentity.BlockEntitySnapshot;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.registries.ForgeRegistries;

/*
 * Reads the current client-side game state and assembles {@link GameContext} POJOs.
 * Data-collection layer
 * Input: Forge/Minecraft APIs
 * Output: Plain records
 */
public final class ContextCollector
{
    private ContextCollector()
    {
    }

    /*
    Collects a snapshot of the local player's current game context.
    Must be called on the client main thread: the nearby block-entity scan iterates
    chunk block-entity maps, which is unsafe off-thread.
    @return assembled context, or {@code null} if the player/world is not available
    */
    public static GameContext collect()
    {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        Level level = mc.level;

        if (player == null || level == null)
        {
            return null;
        }

        BlockPos blockPos = player.blockPosition();
        List<ModEntry> mods = collectMods();

        return new GameContext(
                collectPosition(blockPos),
                collectDimensionId(level),
                collectBiomeId(level, blockPos),
                collectInventory(player.getInventory()),
                mods,
                collectActivities(),
                collectNearbyBlockEntities(level, blockPos),
                AdvancementCollector.collectCompleted(),
                ModpackFingerprint.fromMods(mods));
    }

    private static ActivitySummary collectActivities()
    {
        return ActivitySummarizer.summarize(ActivityRecorder.log());
    }

    private static List<BlockEntitySnapshot> collectNearbyBlockEntities(Level level, BlockPos blockPos)
    {
        // Shared chain, so third-party adapters registered via ContextRegistries apply here.
        return BlockEntityScanner.scan(level, blockPos, ContextRegistries.blockEntityAdapters());
    }

    /*
    Converts a Minecraft block position into the contract {@link Position} POJO.
    BlockPos - game type;
    Position is what we serialize as {@code context.position}.
    */
    private static Position collectPosition(BlockPos blockPos)
    {
        return new Position(blockPos.getX(), blockPos.getY(), blockPos.getZ());
    }

    private static String collectDimensionId(Level level)
    {
        return level.dimension().location().toString();
    }

    private static String collectBiomeId(Level level, BlockPos blockPos)
    {
        return level.getBiome(blockPos)
                .unwrapKey()
                .map(key -> key.location().toString())
                .orElse(null);
    }

    private static List<InventoryEntry> collectInventory(Inventory inventory)
    {
        List<InventoryEntry> entries = new ArrayList<>();

        for (int slot = 0; slot < inventory.getContainerSize(); slot++)
        {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty())
            {
                continue;
            }

            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (itemId == null)
            {
                continue;
            }

            entries.add(new InventoryEntry(itemId.toString(), stack.getCount()));
        }
        return entries;
    }

    private static List<ModEntry> collectMods()
    {
        List<ModEntry> entries = new ArrayList<>();
        for (IModInfo modInfo : ModList.get().getMods())
        {
            entries.add(new ModEntry(modInfo.getModId(), modInfo.getVersion().toString()));
        }
        return entries;
    }
}
