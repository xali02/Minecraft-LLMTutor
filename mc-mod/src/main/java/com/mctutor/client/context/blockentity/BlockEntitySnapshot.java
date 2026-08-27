package com.mctutor.client.context.blockentity;

import com.google.gson.annotations.SerializedName;
import com.mctutor.client.context.InventoryEntry;

import java.util.List;

/**
 * Semantic snapshot of one nearby block entity for context transmission.
 * Maps to an element of {@code context.nearby_block_entities[]} in the contract.
 * Pure data: no Minecraft / Forge types.
 *
 * @param observedAgeMillis how long ago the contents were seen; {@code null} unless
 *                          {@code contentsState} is {@link ContentsState#OBSERVED}
 */
public record BlockEntitySnapshot(
        String type,
        int x,
        int y,
        int z,
        String summary,
        @SerializedName("contents_state") ContentsState contentsState,
        @SerializedName("observed_age_millis") Long observedAgeMillis,
        List<InventoryEntry> contents)
{
    public BlockEntitySnapshot
    {
        contents = List.copyOf(contents);
        if (contentsState == ContentsState.UNKNOWN && (observedAgeMillis != null || !contents.isEmpty()))
        {
            throw new IllegalArgumentException("UNKNOWN contents must carry no age and no items");
        }
        if (contentsState == ContentsState.OBSERVED && observedAgeMillis == null)
        {
            throw new IllegalArgumentException("OBSERVED contents must carry an age");
        }
    }

    /** Nothing is known about the contents. */
    public static BlockEntitySnapshot unknown(String type, int x, int y, int z, String summary)
    {
        return new BlockEntitySnapshot(type, x, y, z, summary, ContentsState.UNKNOWN, null, List.of());
    }

    /**
     * The contents were seen {@code ageMillis} ago. An empty {@code contents} list here means
     * the container was genuinely empty at that moment.
     */
    public static BlockEntitySnapshot observed(
            String type,
            int x,
            int y,
            int z,
            String summary,
            long ageMillis,
            List<InventoryEntry> contents)
    {
        return new BlockEntitySnapshot(type, x, y, z, summary, ContentsState.OBSERVED, ageMillis, contents);
    }
}
