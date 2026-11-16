package com.mctutor.client.settings;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Client-side companion preferences kept in {@code config/mctutor-client.properties}: the name and
 * appearance requested for the companion, and voice input options. LLM settings live in
 * {@code EngineConfig}. Plain data with a file round-trip, so it is unit-tested.
 *
 * @param skin      one of {@link #PRESET_SKINS}, {@code file:<name>} for {@code config/mctutor/skins/<name>.png},
 *                  or {@code player:<Name>} for that player's skin
 * @param voiceRoute {@code chat} sends transcripts as conversation, {@code command} as a direct instruction
 */
public record ClientSettings(String companionName, String skin, boolean slim, boolean voiceEnabled, String sttBaseUrl,
                             String sttApiKey, String sttModel, String sttLanguage, String voiceRoute, int maxRecordSeconds)
{
    public static final List<String> PRESET_SKINS = List.of("steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri");
    public static final Pattern SKIN = Pattern.compile("(steve|alex|ari|efe|kai|makena|noor|sunny|zuri)"
            + "|file:[a-z0-9_.-]{1,40}|player:[A-Za-z0-9_]{3,16}");
    public static final String FILE_NAME = "mctutor-client.properties";

    public ClientSettings
    {
        companionName = companionName == null ? "" : companionName.trim();
        skin = skin == null || !SKIN.matcher(skin).matches() ? "steve" : skin;
        sttBaseUrl = sttBaseUrl == null || sttBaseUrl.isBlank() ? "https://api.openai.com/v1" : sttBaseUrl.trim();
        sttApiKey = sttApiKey == null ? "" : sttApiKey.trim();
        sttModel = sttModel == null || sttModel.isBlank() ? "whisper-1" : sttModel.trim();
        sttLanguage = sttLanguage == null ? "" : sttLanguage.trim();
        voiceRoute = "command".equals(voiceRoute) ? "command" : "chat";
        maxRecordSeconds = Math.max(2, Math.min(30, maxRecordSeconds));
    }

    public static ClientSettings defaults()
    {
        return new ClientSettings("", "steve", false, false, "", "", "", "", "chat", 10);
    }

    public static ClientSettings load(Path path)
    {
        if (!Files.exists(path))
        {
            return defaults();
        }
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(path))
        {
            p.load(in);
        }
        catch (IOException error)
        {
            return defaults();
        }
        int seconds;
        try
        {
            seconds = Integer.parseInt(p.getProperty("voice.max_seconds", "10").trim());
        }
        catch (NumberFormatException error)
        {
            seconds = 10;
        }
        return new ClientSettings(p.getProperty("companion.name", ""), p.getProperty("companion.skin", "steve"),
                Boolean.parseBoolean(p.getProperty("companion.slim", "false")), Boolean.parseBoolean(p.getProperty("voice.enabled", "false")),
                p.getProperty("voice.stt_base_url", ""), p.getProperty("voice.stt_api_key", ""), p.getProperty("voice.stt_model", ""),
                p.getProperty("voice.language", ""), p.getProperty("voice.route", "chat"), seconds);
    }

    public void save(Path path) throws IOException
    {
        Properties p = new Properties();
        p.setProperty("companion.name", companionName);
        p.setProperty("companion.skin", skin);
        p.setProperty("companion.slim", Boolean.toString(slim));
        p.setProperty("voice.enabled", Boolean.toString(voiceEnabled));
        p.setProperty("voice.stt_base_url", sttBaseUrl);
        p.setProperty("voice.stt_api_key", sttApiKey);
        p.setProperty("voice.stt_model", sttModel);
        p.setProperty("voice.language", sttLanguage);
        p.setProperty("voice.route", voiceRoute);
        p.setProperty("voice.max_seconds", Integer.toString(maxRecordSeconds));
        if (path.getParent() != null)
        {
            Files.createDirectories(path.getParent());
        }
        try (OutputStream out = Files.newOutputStream(path))
        {
            p.store(out, "MCTutor client settings (edit in game: settings key or /mctutor config)");
        }
    }
}
