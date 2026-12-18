package com.mctutor.quest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mctutor.knowledge.guide.GuideSection;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Generated tutorials, one file per mod ({@code <dir>/<modid>.json}), each saved with the key it
 * was made for: the mod's version, a hash of its guide passages and {@link #FORMAT}. A plan is
 * read back only while its key still matches, so a mod is sent to the model again only when it
 * is updated, its guide changes, or the tutorial pass itself changes.
 */
public final class TutorialCache
{
    /** Bumped when the tutorial pass changes what it writes, so old plans are made again. */
    public static final String FORMAT = "1";

    private final Path dir;

    public TutorialCache(Path dir)
    {
        this.dir = dir;
    }

    public Path dir()
    {
        return dir;
    }

    /** The key a mod's tutorial is saved under. */
    public static String key(String modVersion, List<GuideSection> guide)
    {
        return modVersion + "|" + guideHash(guide) + "|" + FORMAT;
    }

    /** A hash of the guide passages' files, headings and text. */
    public static String guideHash(List<GuideSection> guide)
    {
        try
        {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (GuideSection section : guide)
            {
                digest.update((section.guide() + "\u0000" + section.heading() + "\u0000" + section.text() + "\u0001")
                        .getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest()).substring(0, 16);
        }
        catch (NoSuchAlgorithmException error)
        {
            throw new IllegalStateException(error);
        }
    }

    /** The plan saved for {@code modId} under {@code key}; empty when none is or it was made for another key. */
    public Optional<TutorialPlan> load(String modId, String key)
    {
        Path file = file(modId);
        if (!Files.isRegularFile(file))
        {
            return Optional.empty();
        }
        try
        {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!root.has("key") || !key.equals(root.get("key").getAsString()) || !root.has("plan"))
            {
                return Optional.empty();
            }
            TutorialPlan plan = TutorialPlan.fromJson(root.get("plan").toString());
            return plan.modId().equals(modId) ? Optional.of(plan) : Optional.empty();
        }
        catch (IOException | RuntimeException error)
        {
            return Optional.empty();
        }
    }

    /** Saves {@code plan} for {@code modId} under {@code key}, replacing what was there. */
    public void save(String modId, String key, TutorialPlan plan) throws IOException
    {
        Files.createDirectories(dir);
        JsonObject root = new JsonObject();
        root.addProperty("mod", modId);
        root.addProperty("key", key);
        root.add("plan", JsonParser.parseString(plan.toJson()));
        Path file = file(modId);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root),
                StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    Path file(String modId)
    {
        return dir.resolve(modId.replaceAll("[^a-z0-9_.-]", "_") + ".json");
    }
}
