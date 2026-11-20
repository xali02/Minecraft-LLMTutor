package com.mctutor.agent.zone;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Decides where the companion may change the world (break or place blocks) on its own initiative,
 * for example to tunnel, climb or bridge towards something it cannot walk to. Pure rules without
 * game types, so they are unit tested.
 *
 * <p>Order of precedence: an explicit protected zone denies, then an explicit free zone allows,
 * then the mode decides. In {@link Mode#AUTO} remembered places (home, buildings) are protected
 * and everywhere else the caller checks whether the spot looks player-built.
 */
public final class ZonePolicy
{
    /** Radius protected around a remembered home in {@link Mode#AUTO}. */
    public static final int HOME_RADIUS = 24;
    /** Radius protected around any other remembered place in {@link Mode#AUTO}. */
    public static final int PLACE_RADIUS = 12;
    /** Vertical half-height of a zone, relative to its radius. */
    private static final double VERTICAL_FACTOR = 0.75;

    public enum Mode
    {
        /** Never break or place blocks on its own initiative outside free zones. */
        STRICT,
        /** Free in the wild, restricted near remembered places and near player-built blocks. */
        AUTO,
        /** Anywhere except protected zones. */
        FREE;

        public static Optional<Mode> parse(String text)
        {
            if (text == null)
            {
                return Optional.empty();
            }
            for (Mode mode : values())
            {
                if (mode.name().equalsIgnoreCase(text.trim()))
                {
                    return Optional.of(mode);
                }
            }
            return Optional.empty();
        }

        public String id()
        {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public enum Kind
    {
        PROTECTED, FREE
    }

    /** A named sphere-like area: a square of {@code radius} around the centre, and 3/4 of that vertically. */
    public record Zone(String name, String dimension, int x, int y, int z, int radius, Kind kind)
    {
        public boolean contains(String dim, int px, int py, int pz)
        {
            return dimension.equals(dim) && Math.abs(px - x) <= radius && Math.abs(pz - z) <= radius
                    && Math.abs(py - y) <= Math.max(4, radius * VERTICAL_FACTOR);
        }

        public String describe()
        {
            return name + ": " + kind.name().toLowerCase(Locale.ROOT) + ", radius " + radius + " around " + x + " " + y + " "
                    + z + (dimension.equals("minecraft:overworld") ? "" : " in " + dimension);
        }
    }

    /** A remembered place, protected in {@link Mode#AUTO}. */
    public record Landmark(String name, String dimension, int x, int y, int z)
    {
    }

    public enum Verdict
    {
        ALLOW,
        DENY,
        /** Allowed unless the spot looks player-built; the caller inspects the blocks around it. */
        CHECK_BUILT
    }

    private ZonePolicy()
    {
    }

    /** May the companion break or place a block at this position on its own initiative? */
    public static Verdict modify(Mode mode, List<Zone> zones, List<Landmark> landmarks, String dim, int x, int y, int z)
    {
        Optional<Zone> explicit = zoneAt(zones, dim, x, y, z);
        if (explicit.isPresent())
        {
            return explicit.get().kind() == Kind.PROTECTED ? Verdict.DENY : Verdict.ALLOW;
        }
        return switch (mode)
        {
            case STRICT -> Verdict.DENY;
            case FREE -> Verdict.ALLOW;
            case AUTO -> nearLandmark(landmarks, dim, x, y, z) ? Verdict.DENY : Verdict.CHECK_BUILT;
        };
    }

    /**
     * May the companion mine a block the player asked for here (gathering)? Only protected zones
     * and, outside {@link Mode#FREE}, remembered places are off limits: a player asking for logs
     * should not get them from their own house.
     */
    public static boolean mayHarvest(Mode mode, List<Zone> zones, List<Landmark> landmarks, String dim, int x, int y, int z)
    {
        Optional<Zone> explicit = zoneAt(zones, dim, x, y, z);
        if (explicit.isPresent())
        {
            return explicit.get().kind() == Kind.FREE;
        }
        return mode == Mode.FREE || !nearLandmark(landmarks, dim, x, y, z);
    }

    /** The zone that applies at a position: protected wins over free where they overlap. */
    public static Optional<Zone> zoneAt(List<Zone> zones, String dim, int x, int y, int z)
    {
        Zone free = null;
        for (Zone zone : zones)
        {
            if (zone.contains(dim, x, y, z))
            {
                if (zone.kind() == Kind.PROTECTED)
                {
                    return Optional.of(zone);
                }
                free = zone;
            }
        }
        return Optional.ofNullable(free);
    }

    static boolean nearLandmark(List<Landmark> landmarks, String dim, int x, int y, int z)
    {
        for (Landmark mark : landmarks)
        {
            int radius = mark.name().equals("home") ? HOME_RADIUS : PLACE_RADIUS;
            if (mark.dimension().equals(dim) && Math.abs(x - mark.x()) <= radius && Math.abs(z - mark.z()) <= radius
                    && Math.abs(y - mark.y()) <= radius)
            {
                return true;
            }
        }
        return false;
    }
}
