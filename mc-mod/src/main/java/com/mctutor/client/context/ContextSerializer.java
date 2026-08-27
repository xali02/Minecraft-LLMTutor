package com.mctutor.client.context;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;

import java.util.List;

/*
* Serializes context POJOs -> JSON (With GSON)
*/
public final class ContextSerializer{
    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()      // More Readable
            .create();                  // Gson Object Create

    private ContextSerializer()
    {
    }

    /**
     * Converts a {@link GameContext} into the {@code context} object JSON string.
     *
     * @param context collected game snapshot; must not be {@code null}
     * @return compact JSON, e.g. {@code {"position":{"x":0,"y":64,"z":0},...}}
     */
    public static String serialize(GameContext context){
        if (context == null){
            throw new IllegalArgumentException("context must not be null");
        }
        return GSON.toJson(context);
    }

    /**
     * Converts a {@link GameContext} into JSON containing only the core player state
     * (position, dimension, biome, inventory, mods, modpack fingerprint).
     *
     * <p>Intended for prompt construction: the bulky fields (activities,
     * nearby block entities, advancements) are rendered as human-readable
     * sections instead, so including them here would duplicate tokens.
     *
     * @param context collected game snapshot; must not be {@code null}
     * @return compact JSON of the core fields only
     */
    public static String serializeCore(GameContext context){
        if (context == null){
            throw new IllegalArgumentException("context must not be null");
        }
        return GSON.toJson(new CoreView(
                context.position(),
                context.dimension(),
                context.biome(),
                context.inventory(),
                context.mods(),
                context.modpackFingerprint()));
    }

    /** Prompt-facing subset of {@link GameContext}; field names mirror the contract. */
    private record CoreView(
            Position position,
            String dimension,
            String biome,
            List<InventoryEntry> inventory,
            List<ModEntry> mods,
            @SerializedName("modpack_fingerprint") String modpackFingerprint)
    {
    }
}
