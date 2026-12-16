package com.mctutor.quest;

import java.util.List;
import java.util.Map;

/**
 * A small structure a {@link QuestKind#BUILD} quest asks for, as data: a centre block, block-state
 * properties it must have, and blocks that must touch it. Nothing here names a particular mod;
 * the tutorial that uses the pattern supplies the ids.
 *
 * @param centre     block id of the centre
 * @param state      block-state properties of the centre, name to value (empty: any state)
 * @param neighbours blocks that must touch the centre, each on its side
 */
public record BuildPattern(String centre, Map<String, String> state, List<Neighbour> neighbours)
{
    /** Where a neighbour may sit relative to the centre. */
    public enum Side
    {
        ANY, ABOVE, BELOW, HORIZONTAL;

        /** Offsets {dx, dy, dz} from the centre that this side allows. */
        int[][] offsets()
        {
            return switch (this)
            {
                case ABOVE -> new int[][]{{0, 1, 0}};
                case BELOW -> new int[][]{{0, -1, 0}};
                case HORIZONTAL -> new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
                case ANY -> new int[][]{{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
            };
        }
    }

    /** A block that must touch the centre on {@code side}. */
    public record Neighbour(String block, Side side)
    {
        public Neighbour
        {
            block = block == null ? "" : block;
            side = side == null ? Side.ANY : side;
        }
    }

    /** The world around a candidate centre, as seen by {@link #matches}. */
    public interface Lookup
    {
        /** Block id at the offset from the centre. */
        String block(int dx, int dy, int dz);

        /** Value of the centre's block-state property, or {@code null} when it has none by that name. */
        String property(String name);
    }

    public BuildPattern
    {
        centre = centre == null ? "" : centre;
        state = state == null ? Map.of() : Map.copyOf(state);
        neighbours = neighbours == null ? List.of()
                : neighbours.stream().filter(n -> n != null).map(n -> new Neighbour(n.block(), n.side())).toList();
    }

    /**
     * {@code true} when the block at offset 0 is the centre with every required property, and each
     * neighbour requirement is met by a touching block on its side.
     */
    public boolean matches(Lookup world)
    {
        if (!centre.equals(world.block(0, 0, 0)))
        {
            return false;
        }
        for (Map.Entry<String, String> property : state.entrySet())
        {
            if (!property.getValue().equals(world.property(property.getKey())))
            {
                return false;
            }
        }
        for (Neighbour neighbour : neighbours)
        {
            boolean found = false;
            for (int[] o : neighbour.side().offsets())
            {
                if (neighbour.block().equals(world.block(o[0], o[1], o[2])))
                {
                    found = true;
                    break;
                }
            }
            if (!found)
            {
                return false;
            }
        }
        return true;
    }

    /** Every block id the pattern names: the centre and the neighbours. */
    public List<String> blocks()
    {
        List<String> out = new java.util.ArrayList<>();
        out.add(centre);
        neighbours.forEach(n -> out.add(n.block()));
        return out;
    }
}
