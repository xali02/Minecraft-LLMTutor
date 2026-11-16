package com.mctutor.agent.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Parses and validates the LLM's plan JSON before anything touches the world. Rejects unknown
 * skills, unknown or missing arguments, wrong types, out-of-range numbers and ids that do not
 * exist in the game's registries. Nothing invalid is ever executed: an invalid plan is returned
 * with its errors so the planner can ask the model to correct it.
 *
 * <p>Expected shape:
 * <pre>{"thought": "...", "done": false, "steps": [{"skill": "gather_blocks", "args": {"block": "minecraft:oak_log", "count": 10}}]}</pre>
 */
public final class PlanValidator
{
    public static final int MAX_STEPS = 12;

    /** Checks ids against the game. Injected so tests can run without a game. */
    public interface IdResolver
    {
        boolean isBlock(String id);

        boolean isItem(String id);

        boolean isEntity(String id);
    }

    public record PlannedStep(String skill, Map<String, Object> args)
    {
        public int intArg(String name, int fallback)
        {
            Object value = args.get(name);
            return value instanceof Integer i ? i : fallback;
        }

        public String stringArg(String name)
        {
            Object value = args.get(name);
            return value == null ? null : value.toString();
        }
    }

    public record Result(List<PlannedStep> steps, boolean done, String thought, List<String> errors)
    {
        public boolean isValid()
        {
            return errors.isEmpty();
        }
    }

    private final Map<String, SkillSpec> specs = new HashMap<>();
    private final IdResolver ids;

    public PlanValidator(List<SkillSpec> catalog, IdResolver ids)
    {
        catalog.forEach(spec -> specs.put(spec.name(), spec));
        this.ids = ids;
    }

    public Result validate(String modelOutput)
    {
        List<String> errors = new ArrayList<>();
        JsonObject root;
        try
        {
            JsonElement parsed = JsonParser.parseString(extractJson(modelOutput));
            if (!parsed.isJsonObject())
            {
                return invalid("the reply must be one JSON object");
            }
            root = parsed.getAsJsonObject();
        }
        catch (JsonParseException | IllegalStateException error)
        {
            return invalid("the reply is not valid JSON: " + error.getMessage());
        }
        String thought = root.has("thought") && root.get("thought").isJsonPrimitive() ? root.get("thought").getAsString() : "";
        boolean done = root.has("done") && root.get("done").isJsonPrimitive() && root.get("done").getAsBoolean();
        List<PlannedStep> steps = new ArrayList<>();
        JsonElement stepsElement = root.get("steps");
        if (stepsElement == null || !stepsElement.isJsonArray())
        {
            if (!done)
            {
                errors.add("\"steps\" must be an array (or set \"done\": true)");
            }
        }
        else
        {
            JsonArray array = stepsElement.getAsJsonArray();
            if (array.size() > MAX_STEPS)
            {
                errors.add("at most " + MAX_STEPS + " steps are allowed, got " + array.size());
            }
            if (array.isEmpty() && !done)
            {
                errors.add("no steps given and \"done\" is not true");
            }
            for (int i = 0; i < array.size() && i < MAX_STEPS; i++)
            {
                validateStep(i, array.get(i), errors).ifPresent(steps::add);
            }
        }
        if (done && !steps.isEmpty())
        {
            errors.add("\"done\": true must not come with steps");
        }
        return new Result(errors.isEmpty() ? List.copyOf(steps) : List.of(), done, thought, List.copyOf(errors));
    }

    private Optional<PlannedStep> validateStep(int index, JsonElement element, List<String> errors)
    {
        String where = "step " + (index + 1);
        if (!element.isJsonObject())
        {
            errors.add(where + ": must be an object");
            return Optional.empty();
        }
        JsonObject step = element.getAsJsonObject();
        if (!step.has("skill") || !step.get("skill").isJsonPrimitive())
        {
            errors.add(where + ": missing \"skill\"");
            return Optional.empty();
        }
        String name = step.get("skill").getAsString();
        SkillSpec spec = specs.get(name);
        if (spec == null)
        {
            errors.add(where + ": unknown skill \"" + name + "\"; allowed: " + String.join(", ", specs.keySet()));
            return Optional.empty();
        }
        JsonObject args = step.has("args") && step.get("args").isJsonObject() ? step.getAsJsonObject("args") : new JsonObject();
        if (step.has("args") && !step.get("args").isJsonObject())
        {
            errors.add(where + ": \"args\" must be an object");
        }
        int before = errors.size();
        Map<String, Object> values = new HashMap<>();
        for (String key : args.keySet())
        {
            if (spec.params().stream().noneMatch(p -> p.name().equals(key)))
            {
                errors.add(where + " (" + name + "): unknown argument \"" + key + "\"");
            }
        }
        for (SkillSpec.Param param : spec.params())
        {
            JsonElement value = args.get(param.name());
            if (value == null || value.isJsonNull())
            {
                if (param.required())
                {
                    errors.add(where + " (" + name + "): missing argument \"" + param.name() + "\"");
                }
                continue;
            }
            checkValue(where + " (" + name + ")." + param.name(), param, value, errors).ifPresent(v -> values.put(param.name(), v));
        }
        return errors.size() == before ? Optional.of(new PlannedStep(name, Map.copyOf(values))) : Optional.empty();
    }

    private Optional<Object> checkValue(String where, SkillSpec.Param param, JsonElement value, List<String> errors)
    {
        if (!value.isJsonPrimitive())
        {
            errors.add(where + ": must be a " + param.type().name().toLowerCase());
            return Optional.empty();
        }
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        switch (param.type())
        {
            case INT ->
            {
                if (!primitive.isNumber() || primitive.getAsDouble() != Math.rint(primitive.getAsDouble()))
                {
                    errors.add(where + ": must be an integer");
                    return Optional.empty();
                }
                double number = primitive.getAsDouble();
                if (number < param.min() || number > param.max())
                {
                    errors.add(where + ": " + (long) number + " is outside " + param.min() + ".." + param.max());
                    return Optional.empty();
                }
                return Optional.of((int) number);
            }
            case STRING ->
            {
                String text = primitive.getAsString();
                if (text.isBlank() || text.length() > 200)
                {
                    errors.add(where + ": must be a non-empty string under 200 characters");
                    return Optional.empty();
                }
                return Optional.of(text);
            }
            default ->
            {
                String id = normalizeId(primitive.getAsString());
                Predicate<String> exists = switch (param.type())
                {
                    case BLOCK_ID -> ids::isBlock;
                    case ITEM_ID -> ids::isItem;
                    default -> ids::isEntity;
                };
                if (id == null || !exists.test(id))
                {
                    errors.add(where + ": \"" + primitive.getAsString() + "\" is not a known "
                            + param.type().name().toLowerCase().replace("_id", "") + " id");
                    return Optional.empty();
                }
                return Optional.of(id);
            }
        }
    }

    /** {@code iron_ore} becomes {@code minecraft:iron_ore}; returns null for malformed ids. */
    static String normalizeId(String raw)
    {
        String id = raw.trim().toLowerCase();
        if (!id.contains(":"))
        {
            id = "minecraft:" + id;
        }
        return id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") ? id : null;
    }

    /** Strips markdown fences or prose around the first JSON object in the reply. */
    static String extractJson(String text)
    {
        if (text == null)
        {
            return "";
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        return start >= 0 && end > start ? text.substring(start, end + 1) : text.trim();
    }

    private static Result invalid(String error)
    {
        return new Result(List.of(), false, "", List.of(error));
    }
}
