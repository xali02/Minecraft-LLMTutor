package com.mctutor.client.engine.tool;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The tools one conversation may use, and the single place a requested call becomes a result.
 *
 * <p>Absorbs everything that can go wrong between the model naming a tool and the tool running:
 * an unknown name, arguments that are not a JSON object, and a tool that breaks its no-throw
 * contract. All three come back as a {@link ToolResult} the model can read, because losing an
 * entire answer to one bad call is far worse than telling the model it guessed wrong.
 */
public final class ToolRegistry
{
    /** Limit the chat completions API places on a function name. */
    private static final int MAX_NAME_LENGTH = 64;

    private final Map<String, LlmTool> byName;

    public ToolRegistry(List<LlmTool> tools)
    {
        Objects.requireNonNull(tools, "tools");
        Map<String, LlmTool> map = new LinkedHashMap<>();
        for (LlmTool tool : tools)
        {
            String name = tool.name();
            if (name == null || name.isBlank())
            {
                throw new IllegalArgumentException("tool name must not be blank");
            }
            if (name.length() > MAX_NAME_LENGTH)
            {
                throw new IllegalArgumentException("tool name exceeds " + MAX_NAME_LENGTH
                        + " characters: " + name);
            }
            if (map.put(name, tool) != null)
            {
                throw new IllegalArgumentException("duplicate tool name: " + name);
            }
        }
        this.byName = Collections.unmodifiableMap(map);
    }

    /** @return the tools to advertise, in registration order so requests stay comparable */
    public List<LlmTool> tools()
    {
        return List.copyOf(byName.values());
    }

    public boolean isEmpty()
    {
        return byName.isEmpty();
    }

    /**
     * Runs one requested call. Never throws.
     */
    public ToolResult execute(ToolCall call)
    {
        Objects.requireNonNull(call, "call");

        LlmTool tool = byName.get(call.name());
        if (tool == null)
        {
            // Listing what does exist gives the model a way back instead of a dead end.
            return ToolResult.invalidArguments("No tool named \"" + call.name()
                    + "\". Available tools: " + String.join(", ", byName.keySet()) + ".");
        }

        JsonObject arguments = parseArguments(call.rawArguments());
        if (arguments == null)
        {
            return ToolResult.invalidArguments("Arguments for " + call.name()
                    + " were not a JSON object. Send them as an object matching the schema.");
        }

        try
        {
            ToolResult result = tool.execute(arguments);
            return result == null
                    ? ToolResult.failed(call.name() + " produced no result.")
                    : result;
        }
        catch (RuntimeException error)
        {
            return ToolResult.failed(call.name() + " could not be run: " + describe(error));
        }
    }

    /** @return the parsed arguments, or {@code null} if they are not a JSON object */
    private static JsonObject parseArguments(String raw)
    {
        try
        {
            JsonElement parsed = JsonParser.parseString(raw);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        }
        catch (JsonParseException error)
        {
            return null;
        }
    }

    private static String describe(RuntimeException error)
    {
        String message = error.getMessage();
        return message == null || message.isBlank()
                ? error.getClass().getSimpleName()
                : error.getClass().getSimpleName() + ": " + message;
    }
}
