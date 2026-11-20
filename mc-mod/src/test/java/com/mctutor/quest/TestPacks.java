package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.RecipeRecord;
import com.mctutor.client.knowledge.TagRecord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** A small synthetic pack: "gears" (a tech mod), "gearaddon" (depends on gears), "farm", and the "lib" library. */
final class TestPacks
{
    private TestPacks()
    {
    }

    static RecipeRecord recipe(String id, String result, String... ingredients)
    {
        List<IngredientRef> refs = new ArrayList<>();
        for (String ingredient : ingredients)
        {
            refs.add(ingredient.startsWith("#") ? IngredientRef.tag(ingredient.substring(1)) : IngredientRef.item(ingredient));
        }
        String type = id.contains("press") ? "gears:pressing" : "minecraft:crafting";
        return new RecipeRecord(id, type, type, refs, result, 1);
    }

    static PackInputs.ItemInfo item(String id, boolean machine)
    {
        String path = PackInputs.path(id);
        return new PackInputs.ItemInfo(id, PackInputs.namespace(id), MilestoneRanker.titleCase(path), machine);
    }

    static List<PackInputs.ModInfo> mods(boolean withAddon)
    {
        List<PackInputs.ModInfo> mods = new ArrayList<>(List.of(
                new PackInputs.ModInfo("minecraft", "Minecraft", "1.20.1", List.of()),
                new PackInputs.ModInfo("lib", "Lib", "1.0", List.of()),
                new PackInputs.ModInfo("gears", "Gears", "2.0", List.of("lib")),
                new PackInputs.ModInfo("farm", "Farm", "1.0", List.of())));
        if (withAddon)
        {
            mods.add(new PackInputs.ModInfo("gearaddon", "Gear Addon", "0.1", List.of("gears")));
        }
        return mods;
    }

    static PackInputs pack(boolean withAddon)
    {
        List<PackInputs.ItemInfo> items = new ArrayList<>(Arrays.asList(
                item("minecraft:iron_ingot", false), item("minecraft:stick", false), item("minecraft:oak_planks", false),
                item("minecraft:ender_eye", false), item("minecraft:wither_skeleton_skull", false),
                item("minecraft:book", false),
                item("lib:widget", false), item("lib:gadget", false), item("lib:doohickey", false),
                item("gears:alloy", false), item("gears:shaft", false), item("gears:cog", false),
                item("gears:press", true), item("gears:casing", false), item("gears:red_seat", false),
                item("gears:blue_seat", false), item("gears:plate", false),
                item("farm:knife", false), item("farm:stove", true), item("farm:soup", false), item("farm:tomato", false)));
        List<RecipeRecord> recipes = new ArrayList<>(Arrays.asList(
                recipe("gears:alloy", "gears:alloy", "minecraft:iron_ingot", "minecraft:stick"),
                recipe("gears:shaft", "gears:shaft", "gears:alloy"),
                recipe("gears:cog", "gears:cog", "gears:shaft", "#minecraft:planks"),
                recipe("gears:casing", "gears:casing", "gears:alloy", "#minecraft:planks"),
                recipe("gears:press", "gears:press", "gears:casing", "gears:shaft", "gears:cog"),
                recipe("gears:press_plate", "gears:plate", "minecraft:iron_ingot"),
                recipe("gears:red_seat", "gears:red_seat", "gears:alloy", "#minecraft:wool"),
                recipe("gears:blue_seat", "gears:blue_seat", "gears:alloy", "#minecraft:wool"),
                recipe("minecraft:iron_block", "minecraft:iron_block", "minecraft:iron_ingot"),
                recipe("minecraft:iron_ingot_from_block", "minecraft:iron_ingot", "minecraft:iron_block"),
                recipe("farm:knife", "farm:knife", "minecraft:iron_ingot", "minecraft:stick"),
                recipe("farm:stove", "farm:stove", "minecraft:iron_ingot", "#minecraft:planks", "#minecraft:wool"),
                recipe("farm:soup", "farm:soup", "farm:tomato", "farm:knife"),
                recipe("farm:tomato_seeds", "farm:tomato", "farm:tomato")));
        if (withAddon)
        {
            items.addAll(List.of(item("gearaddon:jetpack", false), item("gearaddon:tank", true),
                    item("gearaddon:nozzle", false)));
            recipes.addAll(List.of(
                    recipe("gearaddon:nozzle", "gearaddon:nozzle", "gears:shaft", "gears:alloy"),
                    recipe("gearaddon:tank", "gearaddon:tank", "gears:casing", "gears:plate"),
                    recipe("gearaddon:jetpack", "gearaddon:jetpack", "gearaddon:tank", "gearaddon:nozzle", "gears:cog")));
        }
        List<TagRecord> tags = List.of(
                new TagRecord("minecraft:planks", TagRecord.REGISTRY_ITEM, List.of("minecraft:oak_planks")),
                new TagRecord("minecraft:wool", TagRecord.REGISTRY_ITEM, List.of("minecraft:white_wool")));
        List<PackInputs.AdvancementInfo> advancements = List.of(
                new PackInputs.AdvancementInfo("gears:root", null, "Gears", "Welcome to gears", "minecraft:book", "task"),
                new PackInputs.AdvancementInfo("gears:first_press", "gears:root", "Pressing matters", "Build a press",
                        "gears:press", "goal"),
                new PackInputs.AdvancementInfo("gears:hidden", "gears:root", null, null, null, null));
        return new PackInputs(mods(withAddon), items, recipes, tags, advancements,
                List.of("minecraft:overworld", "farm:greenhouse"),
                List.of(new PackInputs.EntityInfo("gears:iron_golem_king", "Iron Golem King")), Set.of("lib"));
    }
}
