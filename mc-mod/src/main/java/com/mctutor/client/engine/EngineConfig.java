package com.mctutor.client.engine;

import com.mctutor.quest.QuestSettings;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;

/**
 * DeepSeek / engine settings loaded from {@code config/mctutor.properties}.
 * The in-game settings screen reads and writes through this class.
 */
public final class EngineConfig
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String FILE_NAME = "mctutor.properties";
    private static final String KEY_API_KEY = "deepseek.api_key";
    private static final String KEY_BASE_URL = "deepseek.base_url";
    private static final String KEY_MODEL = "deepseek.model";
    private static final String KEY_TIMEOUT_SECONDS = "deepseek.timeout_seconds";

    private static final String DEFAULT_BASE_URL = "https://api.deepseek.com";
    private static final String DEFAULT_MODEL = "deepseek-v4-flash";
    private static final double DEFAULT_TIMEOUT_SECONDS = 30.0;

    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final Duration timeout;

    public EngineConfig(String apiKey, String baseUrl, String model, Duration timeout)
    {
        this.apiKey = apiKey;
        this.baseUrl = Objects.requireNonNull(baseUrl, "baseUrl");
        this.model = Objects.requireNonNull(model, "model");
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isZero() || timeout.isNegative())
        {
            throw new IllegalArgumentException("timeout must be positive");
        }
    }

    /** Path to {@code <game>/config/mctutor.properties}. */
    public static Path configPath()
    {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    /**
     * Loads settings from disk. If the file is missing, writes a template with defaults
     * and returns those defaults (API key empty).
     */
    public static EngineConfig load()
    {
        return load(configPath());
    }

    /** Loads from an explicit file (the settings screen and tests use this). */
    public static EngineConfig load(Path path)
    {
        if (!Files.exists(path))
        {
            EngineConfig defaults = defaults();
            try
            {
                defaults.save(path);
                LOGGER.info("Created engine config template at {}", path.toAbsolutePath());
            }
            catch (IOException error)
            {
                LOGGER.warn("Could not create engine config template at {}: {}", path, error.toString());
            }
            return defaults;
        }

        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(path))
        {
            properties.load(in);
        }
        catch (IOException error)
        {
            LOGGER.warn("Failed to read {}; using defaults. Cause: {}", path, error.toString());
            return defaults();
        }

        return fromProperties(properties);
    }

    /** Writes the current values to {@link #configPath()}. Creates parent dirs if needed. */
    public void save() throws IOException
    {
        save(configPath());
    }

    public void save(Path path) throws IOException
    {
        Path parent = path.getParent();
        if (parent != null)
        {
            Files.createDirectories(parent);
        }

        // Keep the keys of other settings in the same file (quests.main_path); a new file gets their defaults.
        Properties properties = new Properties();
        if (Files.exists(path))
        {
            try (InputStream in = Files.newInputStream(path))
            {
                properties.load(in);
            }
        }
        properties.putAll(toProperties());
        properties.putIfAbsent(QuestSettings.KEY_MAIN_PATH, Boolean.toString(QuestSettings.DEFAULTS.mainPath()));
        try (OutputStream out = Files.newOutputStream(path))
        {
            properties.store(out, "MCTutor settings: the AI engine and the quest graph (edit by hand)");
        }
    }

    public Optional<String> apiKey()
    {
        if (apiKey == null || apiKey.isBlank())
        {
            return Optional.empty();
        }
        return Optional.of(apiKey);
    }

    public String baseUrl()
    {
        return baseUrl;
    }

    public String model()
    {
        return model;
    }

    public Duration timeout()
    {
        return timeout;
    }

    public static EngineConfig defaults()
    {
        return new EngineConfig(
                "",
                DEFAULT_BASE_URL,
                DEFAULT_MODEL,
                Duration.ofMillis(Math.round(DEFAULT_TIMEOUT_SECONDS * 1000.0)));
    }

    private static EngineConfig fromProperties(Properties properties)
    {
        String apiKey = properties.getProperty(KEY_API_KEY, "");
        String baseUrl = properties.getProperty(KEY_BASE_URL, DEFAULT_BASE_URL).trim();
        if (baseUrl.isEmpty())
        {
            baseUrl = DEFAULT_BASE_URL;
        }
        String model = properties.getProperty(KEY_MODEL, DEFAULT_MODEL).trim();
        if (model.isEmpty())
        {
            model = DEFAULT_MODEL;
        }

        double timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;
        String timeoutRaw = properties.getProperty(KEY_TIMEOUT_SECONDS);
        if (timeoutRaw != null && !timeoutRaw.isBlank())
        {
            try
            {
                timeoutSeconds = Double.parseDouble(timeoutRaw.trim());
            }
            catch (NumberFormatException ignored)
            {
                LOGGER.warn("Invalid {}: {}; using {}", KEY_TIMEOUT_SECONDS, timeoutRaw, DEFAULT_TIMEOUT_SECONDS);
            }
        }
        if (timeoutSeconds <= 0)
        {
            LOGGER.warn("{} must be > 0; using {}", KEY_TIMEOUT_SECONDS, DEFAULT_TIMEOUT_SECONDS);
            timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;
        }

        return new EngineConfig(
                apiKey == null ? "" : apiKey.trim(),
                baseUrl,
                model,
                Duration.ofMillis(Math.round(timeoutSeconds * 1000.0)));
    }

    private Properties toProperties()
    {
        Properties properties = new Properties();
        properties.setProperty(KEY_API_KEY, apiKey == null ? "" : apiKey);
        properties.setProperty(KEY_BASE_URL, baseUrl);
        properties.setProperty(KEY_MODEL, model);
        properties.setProperty(KEY_TIMEOUT_SECONDS, Double.toString(timeout.toMillis() / 1000.0));
        return properties;
    }
}
