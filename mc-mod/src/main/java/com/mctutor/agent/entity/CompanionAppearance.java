package com.mctutor.agent.entity;

import net.minecraft.network.chat.Component;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Server-side rules for renaming and reskinning a companion on the owner's request: names are
 * trimmed, stripped of formatting codes and limited to 24 characters; skins must match the
 * accepted forms (default skin, local file name, or player name), so a client cannot push
 * arbitrary paths or strings into synced entity data.
 */
public final class CompanionAppearance
{
    public static final int MAX_NAME = 24;
    public static final Pattern SKIN = Pattern.compile("(steve|alex|ari|efe|kai|makena|noor|sunny|zuri)"
            + "|file:[a-z0-9_.-]{1,40}|player:[A-Za-z0-9_]{3,16}");

    private CompanionAppearance()
    {
    }

    /** Applies the request; returns an error message when it was refused. */
    public static Optional<String> apply(CompanionEntity companion, String name, String skin, boolean slim)
    {
        String clean = name == null ? "" : name.replaceAll("§.", "").replaceAll("\\p{Cntrl}", "").trim();
        if (clean.length() > MAX_NAME)
        {
            return Optional.of("name longer than " + MAX_NAME + " characters");
        }
        if (skin == null || !SKIN.matcher(skin).matches())
        {
            return Optional.of("unsupported skin '" + skin + "'");
        }
        if (!clean.isEmpty())
        {
            companion.setCustomName(Component.literal(clean));
        }
        companion.setAppearance(skin, slim);
        return Optional.empty();
    }
}
