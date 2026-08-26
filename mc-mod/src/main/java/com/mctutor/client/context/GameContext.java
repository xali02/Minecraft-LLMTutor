package com.mctutor.client.context;

import com.mctutor.client.context.activity.ActivitySummary;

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
        ActivitySummary activities)
{
    public GameContext
    {
        inventory = List.copyOf(inventory);
        mods = List.copyOf(mods);
    }
}
