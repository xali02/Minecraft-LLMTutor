package com.mctutor.client.engine.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * Lets the model search the knowledge base built from the live registries and recipes: one
 * document per item, block, creature and mod of the installed pack, including mods that have no
 * hand-written guide.
 */
public final class GameKnowledgeTool implements LlmTool
{
    public static final String NAME = "search_game_knowledge";
    private static final String ARG_QUERY = "query";

    /** One search hit: the document id and its text. */
    public record Hit(String id, String text)
    {
    }

    private final Function<String, List<Hit>> search;

    public GameKnowledgeTool(Function<String, List<Hit>> search)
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
        return "Search facts read from this game's registries and recipes: what an item, block, creature or "
                + "mod is, how it is made, what uses it, what tool mines it, a creature's health. Covers every "
                + "installed mod, also those without a guide. The query is a few keywords or an id such as "
                + "'create:mechanical_press' or 'zinc ore'.";
    }

    @Override
    public JsonObject parametersSchema()
    {
        JsonObject query = new JsonObject();
        query.addProperty("type", "string");
        query.addProperty("description", "keywords or an item, block or entity id");
        JsonObject properties = new JsonObject();
        properties.add(ARG_QUERY, query);
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        JsonArray required = new JsonArray();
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
        List<Hit> hits = search.apply(query);
        if (hits.isEmpty())
        {
            return ToolResult.notFound("Nothing in this game's registries matches '" + query + "'.");
        }
        StringBuilder out = new StringBuilder();
        hits.forEach(h -> out.append(h.text()).append('\n'));
        return ToolResult.ok("game:" + hits.get(0).id(), out.toString().strip());
    }
}
