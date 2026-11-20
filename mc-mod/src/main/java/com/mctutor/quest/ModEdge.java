package com.mctutor.quest;

/**
 * An approximate link between two mods on the pack map, drawn thicker for a higher weight.
 *
 * @param from   the mod that uses, extends or shares with {@code to}
 * @param weight 0..1, strength relative to the pack's strongest edge
 */
public record ModEdge(String from, String to, Kind kind, double weight, String reason)
{
    public enum Kind
    {
        /** {@code from}'s recipes use {@code to}'s items. */
        REQUIRES,
        /** {@code from} declares a dependency on {@code to} in its mods.toml. */
        ADDON_OF,
        /** Both mods' recipes use the same material tags. */
        SHARES_MATERIALS
    }

    public boolean touches(String modId)
    {
        return from.equals(modId) || to.equals(modId);
    }
}
