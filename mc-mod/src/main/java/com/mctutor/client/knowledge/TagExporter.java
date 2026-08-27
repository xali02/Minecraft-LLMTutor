package com.mctutor.client.knowledge;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.tags.ITag;
import net.minecraftforge.registries.tags.ITagManager;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * Dumps bound item and block tags from Forge's {@link ITagManager}.
 * Item tags are the ones recipes query; block tags are included for completeness.
 */
public final class TagExporter
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private TagExporter()
    {
    }

    /**
     * @return bound, non-empty item and block tags, sorted by registry then id
     */
    public static List<TagRecord> export()
    {
        List<TagRecord> records = new ArrayList<>();
        records.addAll(exportRegistry(
                TagRecord.REGISTRY_ITEM,
                ForgeRegistries.ITEMS,
                ForgeRegistries.ITEMS::getKey));
        records.addAll(exportRegistry(
                TagRecord.REGISTRY_BLOCK,
                ForgeRegistries.BLOCKS,
                ForgeRegistries.BLOCKS::getKey));
        records.sort(Comparator.comparing(TagRecord::registry).thenComparing(TagRecord::id));
        return List.copyOf(records);
    }

    private static <V> List<TagRecord> exportRegistry(
            String registryName,
            IForgeRegistry<V> registry,
            Function<V, ResourceLocation> idOf)
    {
        ITagManager<V> tags = registry.tags();
        if (tags == null)
        {
            LOGGER.debug("No tag manager for registry {}", registryName);
            return List.of();
        }

        List<TagRecord> records = new ArrayList<>();
        for (ITag<V> tag : tags)
        {
            if (!tag.isBound() || tag.isEmpty())
            {
                continue;
            }
            try
            {
                records.add(toRecord(registryName, tag, idOf));
            }
            catch (RuntimeException error)
            {
                LOGGER.debug("Skipping tag {}/{}: {}", registryName, tag.getKey(), error.toString());
            }
        }
        return records;
    }

    private static <V> TagRecord toRecord(String registryName, ITag<V> tag, Function<V, ResourceLocation> idOf)
    {
        String id = tag.getKey().location().toString();
        List<String> members = new ArrayList<>();
        for (V value : tag)
        {
            ResourceLocation memberId = idOf.apply(value);
            if (memberId != null)
            {
                members.add(memberId.toString());
            }
        }
        members.sort(Comparator.naturalOrder());
        return new TagRecord(id, registryName, members);
    }
}
