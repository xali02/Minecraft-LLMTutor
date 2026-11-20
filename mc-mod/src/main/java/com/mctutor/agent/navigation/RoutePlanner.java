package com.mctutor.agent.navigation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.function.Predicate;

/**
 * Plans a route for a two-block-tall walker when plain walking cannot reach the goal: through
 * doors, up and down single blocks, and, where allowed, by breaking blocks in the way (tunnel),
 * placing blocks (bridge a gap, build a step, pillar up) or digging down. A* over feet positions;
 * world changes cost much more than walking, so a detour is preferred when one exists.
 *
 * <p>Pure: the world is read through {@link Grid}, which also encodes what may be broken or built
 * (zones, protected blocks, hazards). Unit tested with an in-memory grid.
 */
public final class RoutePlanner
{
    /** Cost of moving one block. Break and place costs are on the same scale. */
    static final double STEP = 1.0;
    /** Extra cost per broken block on top of its break time, so detours win over tunnels. */
    static final double BREAK_PENALTY = 4.0;
    /** Cost per placed block. */
    static final double PLACE_COST = 5.0;
    /** Ticks of breaking that cost as much as one step of walking. */
    static final double TICKS_PER_STEP = 5.0;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public record P(int x, int y, int z)
    {
        public P offset(int dx, int dy, int dz)
        {
            return new P(x + dx, y + dy, z + dz);
        }

        public P up(int n)
        {
            return new P(x, y + n, z);
        }

        public double distanceTo(double cx, double cy, double cz)
        {
            double dx = x + 0.5 - cx;
            double dy = y - cy;
            double dz = z + 0.5 - cz;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public enum Kind
    {
        /** Air or anything without collision. */
        OPEN,
        /** A door or gate that the walker opens by hand: passable, not a floor. */
        DOOR,
        /** Water: passable (swimming), not a floor. */
        WATER,
        /** Blocks movement and can be stood on. */
        SOLID,
        /** Blocks movement but is no floor (fences and walls are too tall to step onto). */
        BARRIER,
        /** Lava, fire, cactus and the like: never entered, stood on, or broken. */
        HAZARD
    }

    /**
     * One cell. {@code breakTicks} is the time to break it with the best carried tool, or -1 when
     * it must not or cannot be broken. {@code placeable} means a block may be placed into it.
     */
    public record Cell(Kind kind, int breakTicks, boolean placeable)
    {
        public static final Cell AIR = new Cell(Kind.OPEN, -1, true);
        public static final Cell AIR_NO_BUILD = new Cell(Kind.OPEN, -1, false);
        public static final Cell DOOR = new Cell(Kind.DOOR, -1, false);
        public static final Cell WATER = new Cell(Kind.WATER, -1, false);
        public static final Cell HAZARD = new Cell(Kind.HAZARD, -1, false);

        public static Cell solid(int breakTicks)
        {
            return new Cell(Kind.SOLID, breakTicks, false);
        }

        public static Cell barrier(int breakTicks)
        {
            return new Cell(Kind.BARRIER, breakTicks, false);
        }

        boolean passable()
        {
            return kind == Kind.OPEN || kind == Kind.DOOR || kind == Kind.WATER;
        }

        boolean floor()
        {
            return kind == Kind.SOLID;
        }
    }

    public interface Grid
    {
        Cell cell(int x, int y, int z);

        default Cell cell(P p)
        {
            return cell(p.x(), p.y(), p.z());
        }
    }

    public enum Move
    {
        /** Walk to a neighbour at the same height (possibly after placing its floor: a bridge). */
        WALK,
        /** Jump onto a neighbour one block higher (possibly after placing that step). */
        STEP_UP,
        /** Walk off an edge onto a neighbour 1-3 blocks lower. */
        DROP,
        /** Jump and place a block underneath: one block straight up. */
        PILLAR,
        /** Break the block underneath and drop one block. */
        DIG_DOWN
    }

    /**
     * One action. {@code breaks} are cleared first (in order), then {@code place} (if any) is set,
     * then the walker moves from {@code from} to {@code to} (feet positions).
     */
    public record Action(Move move, P from, P to, List<P> breaks, P place)
    {
        public String describe()
        {
            return move.name().toLowerCase() + " to " + to.x() + " " + to.y() + " " + to.z()
                    + (breaks.isEmpty() ? "" : ", breaking " + breaks.size()) + (place == null ? "" : ", placing 1");
        }
    }

    public record Route(List<Action> actions, int breaks, int places, double cost, int expanded)
    {
        public String summary()
        {
            return actions.size() + " move(s), " + breaks + " block(s) to break, " + places + " to place";
        }
    }

    /**
     * @param maxNodes  search budget
     * @param maxPlaces blocks available for placing (0 = no building)
     * @param radius    how far (each axis) the route may stray from the start
     */
    public record Limits(int maxNodes, int maxPlaces, int radius)
    {
    }

    private record Node(P pos, double g, double f, int places, int breaks)
    {
    }

    private RoutePlanner()
    {
    }

    /**
     * Finds the cheapest route from {@code start} (feet) to any feet position accepted by {@code goal}.
     * {@code tx, ty, tz} is the point the heuristic aims at (the goal centre).
     */
    public static Optional<Route> plan(Grid grid, P start, Predicate<P> goal, double tx, double ty, double tz, Limits limits)
    {
        if (goal.test(start))
        {
            return Optional.of(new Route(List.of(), 0, 0, 0, 0));
        }
        Map<P, Double> best = new HashMap<>();
        Map<P, Action> cameBy = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f(), b.f()));
        best.put(start, 0.0);
        open.add(new Node(start, 0, start.distanceTo(tx, ty, tz), 0, 0));
        int expanded = 0;
        while (!open.isEmpty() && expanded < limits.maxNodes())
        {
            Node node = open.poll();
            if (node.g() > best.getOrDefault(node.pos(), Double.MAX_VALUE) + 1e-9)
            {
                continue;
            }
            expanded++;
            if (goal.test(node.pos()))
            {
                return Optional.of(rebuild(cameBy, start, node, expanded));
            }
            for (Candidate next : neighbours(grid, node.pos(), node.places() < limits.maxPlaces()))
            {
                P to = next.action().to();
                if (Math.abs(to.x() - start.x()) > limits.radius() || Math.abs(to.y() - start.y()) > limits.radius()
                        || Math.abs(to.z() - start.z()) > limits.radius())
                {
                    continue;
                }
                int places = node.places() + (next.action().place() == null ? 0 : 1);
                if (places > limits.maxPlaces())
                {
                    continue;
                }
                double g = node.g() + next.cost();
                if (g < best.getOrDefault(to, Double.MAX_VALUE) - 1e-9)
                {
                    best.put(to, g);
                    cameBy.put(to, next.action());
                    open.add(new Node(to, g, g + to.distanceTo(tx, ty, tz), places,
                            node.breaks() + next.action().breaks().size()));
                }
            }
        }
        return Optional.empty();
    }

    private record Candidate(Action action, double cost)
    {
    }

    /** All moves from a standing position. */
    static List<Candidate> neighbours(Grid grid, P p, boolean canPlace)
    {
        List<Candidate> out = new ArrayList<>(12);
        for (int[] side : SIDES)
        {
            P n = p.offset(side[0], 0, side[1]);
            walk(grid, p, n, canPlace, out);
            stepUp(grid, p, n, canPlace, out);
            for (int k = 1; k <= 3; k++)
            {
                if (drop(grid, p, n, k, out))
                {
                    break;
                }
            }
        }
        pillar(grid, p, canPlace, out);
        digDown(grid, p, out);
        return out;
    }

    private static void walk(Grid grid, P p, P n, boolean canPlace, List<Candidate> out)
    {
        List<P> breaks = new ArrayList<>(2);
        double clear = clear(grid, n, breaks) + clear(grid, n.up(1), breaks);
        if (Double.isInfinite(clear))
        {
            return;
        }
        Cell floor = grid.cell(n.up(-1));
        if (floor.floor())
        {
            out.add(new Candidate(new Action(Move.WALK, p, n, List.copyOf(breaks), null), STEP + clear));
        }
        else if (canPlace && floor.placeable() && floor.kind() != Kind.HAZARD)
        {
            // Bridge: place the floor of the next cell (it is supported by our own floor's side).
            out.add(new Candidate(new Action(Move.WALK, p, n, List.copyOf(breaks), n.up(-1)), STEP + PLACE_COST + clear));
        }
    }

    private static void stepUp(Grid grid, P p, P n, boolean canPlace, List<Candidate> out)
    {
        Cell step = grid.cell(n);
        P place = null;
        if (!step.floor())
        {
            // A step can only be built where there is no floor to walk to at this height.
            if (!canPlace || !step.placeable() || !grid.cell(n.up(-1)).floor())
            {
                return;
            }
            place = n;
        }
        List<P> breaks = new ArrayList<>(3);
        double clear = clear(grid, p.up(2), breaks) + clear(grid, n.up(1), breaks) + clear(grid, n.up(2), breaks);
        if (Double.isInfinite(clear))
        {
            return;
        }
        out.add(new Candidate(new Action(Move.STEP_UP, p, n.up(1), List.copyOf(breaks), place),
                STEP * 2 + clear + (place == null ? 0 : PLACE_COST)));
    }

    /** Returns true when this depth ends the scan (a floor or an obstacle was found). */
    private static boolean drop(Grid grid, P p, P n, int k, List<Candidate> out)
    {
        if (k == 1)
        {
            // The top two cells may be broken; the fall column below must already be open.
            List<P> breaks = new ArrayList<>(2);
            double clear = clear(grid, n, breaks) + clear(grid, n.up(1), breaks);
            if (Double.isInfinite(clear) || grid.cell(n.up(-1)).floor())
            {
                return true; // blocked, or a walk (not a drop)
            }
        }
        Cell column = grid.cell(n.up(-k));
        if (!column.passable() || column.kind() == Kind.HAZARD)
        {
            return true;
        }
        Cell landing = grid.cell(n.up(-k - 1));
        if (landing.kind() == Kind.HAZARD)
        {
            return true;
        }
        if (!landing.floor())
        {
            return false; // keep falling
        }
        List<P> breaks = new ArrayList<>(2);
        double clear = clear(grid, n, breaks) + clear(grid, n.up(1), breaks);
        out.add(new Candidate(new Action(Move.DROP, p, n.up(-k), List.copyOf(breaks), null), STEP + 0.5 * k + clear));
        return true;
    }

    private static void pillar(Grid grid, P p, boolean canPlace, List<Candidate> out)
    {
        Cell feet = grid.cell(p);
        if (!canPlace || !feet.placeable() || feet.kind() != Kind.OPEN)
        {
            return;
        }
        List<P> breaks = new ArrayList<>(1);
        double clear = clear(grid, p.up(2), breaks);
        if (Double.isInfinite(clear))
        {
            return;
        }
        out.add(new Candidate(new Action(Move.PILLAR, p, p.up(1), List.copyOf(breaks), p), STEP * 2 + PLACE_COST + clear));
    }

    private static void digDown(Grid grid, P p, List<Candidate> out)
    {
        P below = p.up(-1);
        Cell floor = grid.cell(below);
        if (floor.kind() != Kind.SOLID || floor.breakTicks() < 0 || !grid.cell(p.up(-2)).floor() || touchesHazard(grid, below))
        {
            return;
        }
        out.add(new Candidate(new Action(Move.DIG_DOWN, p, below, List.of(below), null),
                STEP + BREAK_PENALTY + floor.breakTicks() / TICKS_PER_STEP));
    }

    /** Cost of making a cell passable (adding it to {@code breaks}), or infinity when impossible. */
    private static double clear(Grid grid, P at, List<P> breaks)
    {
        Cell cell = grid.cell(at);
        if (cell.kind() == Kind.HAZARD)
        {
            return Double.POSITIVE_INFINITY;
        }
        if (cell.passable())
        {
            return 0;
        }
        if (cell.breakTicks() < 0 || touchesHazard(grid, at))
        {
            return Double.POSITIVE_INFINITY;
        }
        breaks.add(at);
        return BREAK_PENALTY + cell.breakTicks() / TICKS_PER_STEP;
    }

    /** Breaking a block next to lava or fire could let it in, so such blocks are never broken. */
    private static boolean touchesHazard(Grid grid, P at)
    {
        return grid.cell(at.offset(1, 0, 0)).kind() == Kind.HAZARD || grid.cell(at.offset(-1, 0, 0)).kind() == Kind.HAZARD
                || grid.cell(at.offset(0, 1, 0)).kind() == Kind.HAZARD || grid.cell(at.offset(0, -1, 0)).kind() == Kind.HAZARD
                || grid.cell(at.offset(0, 0, 1)).kind() == Kind.HAZARD || grid.cell(at.offset(0, 0, -1)).kind() == Kind.HAZARD;
    }

    private static Route rebuild(Map<P, Action> cameBy, P start, Node end, int expanded)
    {
        List<Action> actions = new ArrayList<>();
        P at = end.pos();
        int breaks = 0;
        int places = 0;
        while (!at.equals(start))
        {
            Action action = cameBy.get(at);
            actions.add(action);
            breaks += action.breaks().size();
            places += action.place() == null ? 0 : 1;
            at = action.from();
        }
        Collections.reverse(actions);
        return new Route(List.copyOf(actions), breaks, places, end.g(), expanded);
    }
}
