package com.mctutor.client.knowledge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * Shared Gson for knowledge pack files. Compact for the dumps, pretty for the manifest.
 */
final class KnowledgeJson
{
    static final Gson COMPACT = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    static final Gson PRETTY = new GsonBuilder()
            .disableHtmlEscaping()
            .setPrettyPrinting()
            .create();

    static final String MANIFEST_FILE = "manifest.json";
    static final String RECIPES_FILE = "recipes.json";
    static final String TAGS_FILE = "tags.json";
    static final String ADVANCEMENTS_FILE = "advancements.json";

    private KnowledgeJson()
    {
    }
}
