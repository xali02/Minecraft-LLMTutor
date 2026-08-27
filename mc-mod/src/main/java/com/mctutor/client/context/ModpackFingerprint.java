package com.mctutor.client.context;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

/**
 * Builds a stable fingerprint of the installed mod set for Knowledge Store matching.
 * Maps to {@code context.modpack_fingerprint} in the contract.
 */
public final class ModpackFingerprint
{
    private ModpackFingerprint()
    {
    }

    /**
     * SHA-256 hex of sorted {@code id@version} lines. Empty mod list → empty string.
     */
    public static String fromMods(List<ModEntry> mods)
    {
        if (mods == null || mods.isEmpty())
        {
            return "";
        }

        List<ModEntry> sorted = new ArrayList<>(mods);
        sorted.sort(Comparator.comparing(ModEntry::id).thenComparing(ModEntry::version));

        StringBuilder payload = new StringBuilder();
        for (ModEntry mod : sorted)
        {
            payload.append(mod.id()).append('@').append(mod.version()).append('\n');
        }

        try
        {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(payload.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        }
        catch (NoSuchAlgorithmException e)
        {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
