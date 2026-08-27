package com.mctutor.client.engine.tool;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * One tool invocation the model asked for.
 *
 * @param id           id assigned by the API; the matching result must quote it back, which is
 *                     how the model pairs answers with requests when it asks for several at once
 * @param name         requested tool name, not guaranteed to match a registered tool
 * @param rawArguments arguments as a JSON string, exactly as returned. Left unparsed on purpose:
 *                     the model can emit malformed JSON, and that has to be reported back to it
 *                     rather than failing the request outright.
 */
public record ToolCall(String id, String name, String rawArguments)
{
    public ToolCall
    {
        if (id == null || id.isBlank())
        {
            throw new IllegalArgumentException("id must not be blank");
        }
        if (name == null || name.isBlank())
        {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (rawArguments == null || rawArguments.isBlank())
        {
            rawArguments = "{}";
        }
    }

    /**
     * The argument values alone, for showing the player what is being looked up. Keys are dropped
     * because the tool name already says what they mean, and a bare {@code minecraft:piston}
     * reads better in chat than the JSON around it.
     *
     * @return the primitive values joined by commas, or the raw text if it is not a JSON object
     */
    public String argumentSummary()
    {
        try
        {
            JsonElement parsed = JsonParser.parseString(rawArguments);
            if (!parsed.isJsonObject())
            {
                return rawArguments;
            }
            List<String> values = new ArrayList<>();
            for (Map.Entry<String, JsonElement> entry : parsed.getAsJsonObject().entrySet())
            {
                if (entry.getValue().isJsonPrimitive())
                {
                    values.add(entry.getValue().getAsString());
                }
            }
            return values.isEmpty() ? rawArguments : String.join(", ", values);
        }
        catch (JsonParseException error)
        {
            return rawArguments;
        }
    }
}
