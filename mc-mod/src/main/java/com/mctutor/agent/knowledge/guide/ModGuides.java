package com.mctutor.agent.knowledge.guide;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.forgespi.language.IModInfo;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The game's guide library: guides bundled in this mod's jar under {@code mod_guides/}, plus
 * {@code config/mctutor/mod_guides/} for the user's own notes. Loaded once on first use, on either
 * side; only guides for loaded mods are returned.
 */
public final class ModGuides
{
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String BUNDLED_FOLDER = "mod_guides";
    /** Mods that are part of the game or this project, never expected to have a guide. */
    public static final Set<String> NOT_GUIDED = Set.of("minecraft", "forge", "mctutor");

    private static GuideLibrary library;

    private ModGuides()
    {
    }

    public static synchronized GuideLibrary library()
    {
        if (library == null)
        {
            List<Path> roots = new ArrayList<>();
            try
            {
                roots.add(ModList.get().getModFileById("mctutor").getFile().findResource(BUNDLED_FOLDER));
            }
            catch (RuntimeException e)
            {
                LOGGER.warn("Bundled mod guides unavailable: {}", e.toString());
            }
            roots.add(userFolder());
            try
            {
                library = GuideLibrary.load(roots);
                LOGGER.info("Loaded {} guide passages for {}", library.size(), library.mods());
            }
            catch (Exception e)
            {
                LOGGER.warn("Could not load mod guides: {}", e.toString());
                library = GuideLibrary.empty();
            }
        }
        return library;
    }

    /** Drops the loaded guides so the next use reads the folders again. */
    public static synchronized void reload()
    {
        library = null;
    }

    public static Path userFolder()
    {
        return FMLPaths.CONFIGDIR.get().resolve("mctutor").resolve(BUNDLED_FOLDER);
    }

    public static boolean installed(String modId)
    {
        return ModList.get() != null && ModList.get().isLoaded(modId);
    }

    /** Guide passages for a question as prompt lines; empty when nothing matches. */
    public static String promptBlock(String query, int limit, int maxChars)
    {
        return library().promptBlock(query, limit, maxChars, ModGuides::installed);
    }

    public static List<GuideSection> search(String query, int limit)
    {
        return library().search(query, limit, ModGuides::installed);
    }

    /** Loaded mods that have no guide. */
    public static List<String> missing()
    {
        List<String> ids = ModList.get().getMods().stream().map(IModInfo::getModId).toList();
        return library().missing(ids, NOT_GUIDED);
    }

    /** Logs which loaded mods have no guide, so a new mod's guide is not forgotten. */
    public static void reportCoverage()
    {
        List<String> missing = missing();
        if (missing.isEmpty())
        {
            LOGGER.info("Every loaded mod has a guide");
        }
        else
        {
            LOGGER.info("Loaded mods without a guide (add notes under {} or {}): {}", BUNDLED_FOLDER, userFolder(), missing);
        }
    }
}
