package com.mctutor.quest;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/**
 * Quest graph settings from {@code config/mctutor.properties}, the file that also holds the
 * engine settings. A missing file, key or unreadable value gives the default.
 *
 * @param mainPath {@code quests.main_path}: add the main path chapter ({@link MainPath}); off by default
 */
public record QuestSettings(boolean mainPath)
{
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final String KEY_MAIN_PATH = "quests.main_path";
    public static final QuestSettings DEFAULTS = new QuestSettings(false);

    /** Reads {@code <game>/config/mctutor.properties}. */
    public static QuestSettings load()
    {
        return load(FMLPaths.CONFIGDIR.get().resolve("mctutor.properties"));
    }

    public static QuestSettings load(Path path)
    {
        if (!Files.exists(path))
        {
            return DEFAULTS;
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(path))
        {
            properties.load(in);
        }
        catch (IOException error)
        {
            LOGGER.warn("Failed to read {}; quest settings use their defaults. Cause: {}", path, error.toString());
            return DEFAULTS;
        }
        return fromProperties(properties);
    }

    /** {@code true} only for the value {@code true} (any case); anything else is the default, off. */
    public static QuestSettings fromProperties(Properties properties)
    {
        String raw = properties.getProperty(KEY_MAIN_PATH, "").trim().toLowerCase(Locale.ROOT);
        return new QuestSettings(raw.equals("true"));
    }
}
