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
    
    public static String serialize(GameContext context){
        if (context == null){
            throw new IllegalArgumentException("context must not be null");
        }
        return GSON.toJson(context);
    }
}
