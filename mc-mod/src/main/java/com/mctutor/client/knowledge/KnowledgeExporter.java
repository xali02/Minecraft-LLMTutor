package com.mctutor.client.knowledge;

import com.google.gson.Gson;
import com.mojang.logging.LogUtils;
import com.mctutor.client.context.ModEntry;
import com.mctutor.client.context.ModpackFingerprint;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Orchestrates knowledge collection and pack I/O. Callers see one method;
 * recipe / tag / advancement details stay in the exporters.
 */
public final class KnowledgeExporter
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private KnowledgeExporter()
    {
    }

    /**
     * Collects from the current client world. Must run on the client main thread.
     *
     * @return assembled pack, or {@code null} if no level is loaded
     */
    public static KnowledgePack collect()
    {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null)
        {
            return null;
        }

        List<ModEntry> mods = collectMods();
        List<RecipeRecord> recipes = RecipeExporter.export(level);
        List<TagRecord> tags = TagExporter.export();
        List<AdvancementNode> advancements = AdvancementTreeExporter.export();

        KnowledgeManifest manifest = new KnowledgeManifest(
                KnowledgeManifest.SCHEMA_VERSION,
                Instant.now().toString(),
                ModpackFingerprint.fromMods(mods),
                SharedConstants.getCurrentVersion().getName(),
                recipes.size(),
                tags.size(),
                advancements.size(),
                mods);
        return new KnowledgePack(manifest, recipes, tags, advancements);
    }

    /**
     * Writes {@code pack} as four JSON files under {@code dir}, creating the directory
     * if needed. Existing files are overwritten.
     */
    public static void write(KnowledgePack pack, Path dir) throws IOException
    {
        if (pack == null)
        {
            throw new IllegalArgumentException("pack must not be null");
        }
        if (dir == null)
        {
            throw new IllegalArgumentException("dir must not be null");
        }

        Files.createDirectories(dir);
        writeJson(dir.resolve(KnowledgeJson.MANIFEST_FILE), pack.manifest(), KnowledgeJson.PRETTY);
        writeJson(dir.resolve(KnowledgeJson.RECIPES_FILE), pack.recipes(), KnowledgeJson.COMPACT);
        writeJson(dir.resolve(KnowledgeJson.TAGS_FILE), pack.tags(), KnowledgeJson.COMPACT);
        writeJson(dir.resolve(KnowledgeJson.ADVANCEMENTS_FILE), pack.advancements(), KnowledgeJson.COMPACT);
        LOGGER.info("Wrote knowledge pack to {} (recipes={}, tags={}, advancements={})",
                dir.toAbsolutePath(),
                pack.recipes().size(),
                pack.tags().size(),
                pack.advancements().size());
    }

    /**
     * Collects from the running game and writes the default export directory.
     *
     * @return the pack, or {@code null} if no level is loaded
     */
    public static KnowledgePack exportToDefaultDir() throws IOException
    {
        KnowledgePack pack = collect();
        if (pack == null)
        {
            return null;
        }
        write(pack, KnowledgePaths.exportDir());
        return pack;
    }

    /** SHA-256 of the currently loaded mod id@version set. */
    public static String currentFingerprint()
    {
        return ModpackFingerprint.fromMods(collectMods());
    }

    private static void writeJson(Path file, Object value, Gson gson) throws IOException
    {
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8))
        {
            gson.toJson(value, writer);
        }
    }

    private static List<ModEntry> collectMods()
    {
        List<ModEntry> entries = new ArrayList<>();
        for (IModInfo modInfo : ModList.get().getMods())
        {
            entries.add(new ModEntry(modInfo.getModId(), modInfo.getVersion().toString()));
        }
        return entries;
    }
}
