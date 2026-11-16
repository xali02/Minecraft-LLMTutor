package com.mctutor.agent.adapter;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mctutor.agent.combat.CombatProfile;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One adapter file: what the companion should know about a mod beyond what vanilla interfaces
 * tell it. Loaded from {@code data/<ns>/mctutor_adapters/*.json} in any mod or datapack, or from
 * {@code config/mctutor/adapters/*.json}. Every field except {@code mod} is optional.
 *
 * <pre>{@code
 * { "mod": "examplemod", "support": "partial", "description": "...",
 *   "combat":   [ { "entity": "examplemod:golem", "attack": "MELEE", "damage": 9, "threat": 7, "tactic": "AVOID", ... } ],
 *   "protected_blocks": [ "examplemod:altar" ],
 *   "machines": [ { "kind": "smelting", "recipe_type": "minecraft:smelting", "blocks": ["examplemod:kiln"],
 *                   "input_slot": 0, "fuel_slot": 1, "output_slot": 2 } ],
 *   "items":    [ { "item": "examplemod:ruby", "roles": ["gem"], "notes": "trade currency" } ],
 *   "notes":    [ "free text facts for the planner" ] }
 * }</pre>
 */
public record ModAdapter(String source, String mod, String support, String description, List<CombatProfile> combat,
                         Set<ResourceLocation> protectedBlocks, List<MachineSpec> machines, List<ItemNote> items,
                         List<String> notes)
{
    public record ItemNote(ResourceLocation item, List<String> roles, String notes)
    {
    }

    public static ModAdapter parse(String source, String json)
    {
        return parse(source, JsonParser.parseString(json).getAsJsonObject());
    }

    public static ModAdapter parse(String source, JsonObject root)
    {
        String mod = required(root, "mod");
        List<CombatProfile> combat = new ArrayList<>();
        for (JsonElement element : array(root, "combat"))
        {
            JsonObject c = element.getAsJsonObject();
            combat.add(new CombatProfile(id(required(c, "entity")).toString(),
                    CombatProfile.AttackType.valueOf(str(c, "attack", "MELEE").toUpperCase(Locale.ROOT)),
                    num(c, "range", 2.5), num(c, "damage", 3.0),
                    CombatProfile.Movement.valueOf(str(c, "movement", "WALK").toUpperCase(Locale.ROOT)),
                    (int) num(c, "threat", 3), CombatProfile.Tactic.valueOf(str(c, "tactic", "ENGAGE").toUpperCase(Locale.ROOT)),
                    num(c, "safe_distance", 0), str(c, "mechanics", ""), str(c, "weaknesses", "")));
        }
        Set<ResourceLocation> protectedBlocks = new LinkedHashSet<>();
        array(root, "protected_blocks").forEach(e -> protectedBlocks.add(id(e.getAsString())));
        List<MachineSpec> machines = new ArrayList<>();
        for (JsonElement element : array(root, "machines"))
        {
            JsonObject m = element.getAsJsonObject();
            Set<ResourceLocation> blocks = new LinkedHashSet<>();
            array(m, "blocks").forEach(e -> blocks.add(id(e.getAsString())));
            if (blocks.isEmpty())
            {
                throw new IllegalArgumentException("machine without blocks in " + source);
            }
            machines.add(new MachineSpec(required(m, "kind"), id(required(m, "recipe_type")), Set.copyOf(blocks),
                    (int) num(m, "input_slot", 0), (int) num(m, "fuel_slot", -1), (int) num(m, "output_slot", 2), mod));
        }
        List<ItemNote> items = new ArrayList<>();
        for (JsonElement element : array(root, "items"))
        {
            JsonObject i = element.getAsJsonObject();
            List<String> roles = new ArrayList<>();
            array(i, "roles").forEach(e -> roles.add(e.getAsString()));
            items.add(new ItemNote(id(required(i, "item")), List.copyOf(roles), str(i, "notes", "")));
        }
        List<String> notes = new ArrayList<>();
        array(root, "notes").forEach(e -> notes.add(e.getAsString()));
        return new ModAdapter(source, mod, str(root, "support", "partial").toLowerCase(Locale.ROOT), str(root, "description", ""),
                List.copyOf(combat), Set.copyOf(protectedBlocks), List.copyOf(machines), List.copyOf(items), List.copyOf(notes));
    }

    private static ResourceLocation id(String raw)
    {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null)
        {
            throw new IllegalArgumentException("bad id " + raw);
        }
        return id;
    }

    private static String required(JsonObject o, String key)
    {
        if (!o.has(key))
        {
            throw new IllegalArgumentException("missing '" + key + "'");
        }
        return o.get(key).getAsString();
    }

    private static String str(JsonObject o, String key, String fallback)
    {
        return o.has(key) ? o.get(key).getAsString() : fallback;
    }

    private static double num(JsonObject o, String key, double fallback)
    {
        return o.has(key) ? o.get(key).getAsDouble() : fallback;
    }

    private static JsonArray array(JsonObject o, String key)
    {
        return o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
    }
}
