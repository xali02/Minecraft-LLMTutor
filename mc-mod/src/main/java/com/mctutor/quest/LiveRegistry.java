package com.mctutor.quest;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Set;

/**
 * {@link QuestValidator.Registry} over the Forge registries, with the dimension and advancement
 * ids of the current world passed in (they are per-world data, not registries).
 */
public record LiveRegistry(Set<String> dimensions, Set<String> advancements) implements QuestValidator.Registry
{
    public LiveRegistry
    {
        dimensions = Set.copyOf(dimensions);
        advancements = Set.copyOf(advancements);
    }

    public static LiveRegistry of(PackInputs inputs)
    {
        return new LiveRegistry(Set.copyOf(inputs.dimensions()),
                Set.copyOf(inputs.advancements().stream().map(PackInputs.AdvancementInfo::id).toList()));
    }

    @Override
    public boolean item(String id)
    {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key != null && ForgeRegistries.ITEMS.containsKey(key);
    }

    @Override
    public boolean dimension(String id)
    {
        return dimensions.contains(id);
    }

    @Override
    public boolean advancement(String id)
    {
        return advancements.contains(id);
    }

    @Override
    public boolean block(String id)
    {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key != null && ForgeRegistries.BLOCKS.containsKey(key);
    }

    @Override
    public boolean entity(String id)
    {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key != null && ForgeRegistries.ENTITY_TYPES.containsKey(key);
    }
}
