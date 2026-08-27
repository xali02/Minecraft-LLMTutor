package com.mctutor.client.context;

import com.google.gson.annotations.SerializedName;
import com.mctutor.client.context.activity.ActivitySummary;
import com.mctutor.client.context.blockentity.BlockEntitySnapshot;

import java.util.List;

/**
 * Snapshot of the current game context sent to the AI Engine.
 * Maps to the {@code context} object in {@code docs/contract.md}.
 */
public record GameContext(
        Position position,
        String dimension,
        String biome,
        List<InventoryEntry> inventory,
        List<ModEntry> mods,
        ActivitySummary activities,
        @SerializedName("nearby_block_entities") List<BlockEntitySnapshot> nearbyBlockEntities,
        List<String> advancements,
        @SerializedName("modpack_fingerprint") String modpackFingerprint)
{
    public GameContext
    {
        inventory = List.copyOf(inventory);
        mods = List.copyOf(mods);
        nearbyBlockEntities = List.copyOf(nearbyBlockEntities);
        advancements = List.copyOf(advancements);
    }
}
