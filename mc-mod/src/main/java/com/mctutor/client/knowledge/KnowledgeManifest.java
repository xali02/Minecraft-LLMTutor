package com.mctutor.client.knowledge;

import com.google.gson.annotations.SerializedName;
import com.mctutor.client.context.ModEntry;

import java.util.List;

/**
 * Pack header written next to the JSON dumps. The fingerprint is how the index
 * decides whether a previously exported pack still matches the running mod set.
 */
public record KnowledgeManifest(
        @SerializedName("schema_version") int schemaVersion,
        @SerializedName("exported_at") String exportedAt,
        @SerializedName("modpack_fingerprint") String modpackFingerprint,
        @SerializedName("minecraft_version") String minecraftVersion,
        @SerializedName("recipe_count") int recipeCount,
        @SerializedName("tag_count") int tagCount,
        @SerializedName("advancement_count") int advancementCount,
        List<ModEntry> mods)
{
    public static final int SCHEMA_VERSION = 1;

    public KnowledgeManifest
    {
        mods = mods == null ? List.of() : List.copyOf(mods);
        if (schemaVersion < 1)
        {
            throw new IllegalArgumentException("schemaVersion must be >= 1");
        }
        if (exportedAt == null || exportedAt.isBlank())
        {
            throw new IllegalArgumentException("exportedAt must not be blank");
        }
        if (modpackFingerprint == null)
        {
            throw new IllegalArgumentException("modpackFingerprint must not be null");
        }
        if (minecraftVersion == null || minecraftVersion.isBlank())
        {
            throw new IllegalArgumentException("minecraftVersion must not be blank");
        }
        if (recipeCount < 0 || tagCount < 0 || advancementCount < 0)
        {
            throw new IllegalArgumentException("counts must be >= 0");
        }
    }
}
