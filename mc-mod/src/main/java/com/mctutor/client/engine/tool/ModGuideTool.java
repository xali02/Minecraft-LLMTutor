package com.mctutor.client.engine.tool;

import com.google.gson.JsonObject;
import com.mctutor.agent.knowledge.guide.GuideSection;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Lets the model search the mod guides: notes on how installed mods work (machines, progression,
 * mechanics), written from each mod's wiki, CurseForge page and mcmod.cn.
 */
public final class ModGuideTool implements LlmTool
{
    public static final String NAME = "search_mod_guides";
    private static final String ARG_QUERY = "query";
    private static final int MAX_PASSAGES = 4;
    private static final int PASSAGE_CHARS = 700;

    private final Function<String, List<GuideSection>> search;

    /** @param search returns the best passages for a query, already limited to installed mods */
    public ModGuideTool(Function<String, List<GuideSection>> search)
    {
        this.search = Objects.requireNonNull(search, "search");
    }

    @Override
    public String name()
    {
        return NAME;
    }

    @Override
    public String description()
    {
        return "Search the guides for the mods installed in this game: how their machines, items, "
                + "mechanics and progression work. Call this before answering a question about a "
                + "modded feature, and prefer it over your own memory of the mod. The query is a few "
                + "keywords such as 'create water wheel stress' or 'botania mana spreader'.";
    }

    @Override
    public JsonObject parametersSchema()
    {
        JsonObject query = new JsonObject();
        query.addProperty("type", "string");
        query.addProperty("description", "keywords: mod name plus the feature asked about");
        JsonObject properties = new JsonObject();
        properties.add(ARG_QUERY, query);
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        com.google.gson.JsonArray required = new com.google.gson.JsonArray();
        required.add(ARG_QUERY);
        schema.add("required", required);
        return schema;
    }

    @Override
    public ToolResult execute(JsonObject arguments)
    {
        if (!arguments.has(ARG_QUERY) || !arguments.get(ARG_QUERY).isJsonPrimitive()
                || arguments.get(ARG_QUERY).getAsString().isBlank())
        {
            return ToolResult.invalidArguments("Pass a non-empty '" + ARG_QUERY + "' string.");
        }
        String query = arguments.get(ARG_QUERY).getAsString();
        List<GuideSection> hits = search.apply(query);
        if (hits.isEmpty())
        {
            return ToolResult.notFound("No guide passage matches '" + query + "'. The installed mods' guides do not cover it.");
        }
        StringBuilder out = new StringBuilder();
        hits.stream().limit(MAX_PASSAGES).forEach(s -> out.append(s.render(PASSAGE_CHARS)).append('\n'));
        return ToolResult.ok("guide:" + hits.get(0).modId(), out.toString().strip());
    }
}
