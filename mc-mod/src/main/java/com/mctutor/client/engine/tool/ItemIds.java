package com.mctutor.client.engine.tool;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mctutor.client.knowledge.KnowledgeIndex;

import java.util.Locale;

/**
 * Everything the tools share about their single {@code item_id} argument: the schema they
 * advertise, reading and canonicalising the value, the wording for the ways it can be wrong,
 * and whether the id exists in this modpack at all.
 *
 * <p>Resource id rules are checked by hand rather than through {@code ResourceLocation}, which
 * keeps this package free of Minecraft types and therefore runnable outside the game.
 */
final class ItemIds
{
    private ItemIds()
    {
    }

    /** Parameter schema for a tool that takes exactly one item id. */
    static JsonObject singleItemSchema(String key)
    {
        JsonObject itemId = new JsonObject();
        itemId.addProperty("type", "string");
        itemId.addProperty("description", "Full resource id of a single item, such as "
                + "\"minecraft:piston\" or \"create:andesite_alloy\". A bare name like \"piston\" "
                + "is read as \"minecraft:piston\". Item tags are not accepted.");

        JsonObject properties = new JsonObject();
        properties.add(key, itemId);

        JsonArray required = new JsonArray();
        required.add(key);

        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        schema.add("required", required);
        schema.addProperty("additionalProperties", false);
        return schema;
    }

    /** @return the raw argument, or {@code null} when absent, non-string, or blank */
    static String read(JsonObject arguments, String key)
    {
        JsonElement element = arguments.get(key);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString())
        {
            return null;
        }
        String value = element.getAsString();
        return value.isBlank() ? null : value;
    }

    static boolean looksLikeTag(String raw)
    {
        return raw.trim().startsWith("#");
    }

    /** @return a canonical {@code namespace:path} id, or {@code null} if it cannot be one */
    static String normalize(String raw)
    {
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        int separator = trimmed.indexOf(':');
        if (separator < 0)
        {
            return isValidPart(trimmed) ? "minecraft:" + trimmed : null;
        }
        if (separator != trimmed.lastIndexOf(':'))
        {
            return null;
        }
        String namespace = trimmed.substring(0, separator);
        String path = trimmed.substring(separator + 1);
        return isValidPart(namespace) && isValidPart(path) ? namespace + ':' + path : null;
    }

    /**
     * Whether the modpack mentions this id anywhere at all. Lets a tool tell the model "you
     * misspelled it" apart from "it exists but not the way you asked", which call for completely
     * different follow-ups.
     */
    static boolean isKnown(KnowledgeIndex index, String itemId)
    {
        return !index.recipesByResult(itemId).isEmpty()
                || !index.recipesByIngredient(itemId).isEmpty()
                || !index.tagsContaining(itemId).isEmpty();
    }

    static ToolResult missing(String key)
    {
        return ToolResult.invalidArguments("Missing required string argument \"" + key + "\".");
    }

    static ToolResult tagRejected(String key, String raw)
    {
        return ToolResult.invalidArguments("\"" + raw + "\" is an item tag, but " + key
                + " must name a single item.");
    }

    static ToolResult malformed(String key, String raw)
    {
        return ToolResult.invalidArguments("\"" + raw + "\" is not a valid resource id for " + key
                + "; expected \"namespace:path\".");
    }

    static ToolResult unknownItem(String itemId)
    {
        return ToolResult.notFound("Unknown item id " + itemId + ". It appears in neither the "
                + "recipes nor the tags of this modpack, so the spelling or the namespace is "
                + "probably wrong.");
    }

    private static boolean isValidPart(String part)
    {
        if (part.isEmpty())
        {
            return false;
        }
        for (int i = 0; i < part.length(); i++)
        {
            char c = part.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.' || c == '/';
            if (!allowed)
            {
                return false;
            }
        }
        return true;
    }
}
