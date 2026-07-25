package com.mctutor.client.context;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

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
}
