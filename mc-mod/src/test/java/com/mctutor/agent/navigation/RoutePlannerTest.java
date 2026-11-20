package com.mctutor.agent.navigation;

import com.mctutor.agent.navigation.RoutePlanner.Cell;
import com.mctutor.agent.navigation.RoutePlanner.Move;
import com.mctutor.agent.navigation.RoutePlanner.P;
import com.mctutor.agent.navigation.RoutePlanner.Route;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoutePlannerTest
{
    /** Flat world: breakable ground below y=0, buildable air from y=0 up; cells can be overridden. */
    private static final class World implements RoutePlanner.Grid
    {
        final Map<P, Cell> cells = new HashMap<>();
        Cell ground = Cell.solid(10);
        Cell air = Cell.AIR;

        World set(int x, int y, int z, Cell cell)
        {
            cells.put(new P(x, y, z), cell);
            return this;
        }

        /** A wall along x = {@code x} from z=-r..r, {@code height} tall. */
        World wall(int x, int r, int height, Cell cell)
        {
            for (int z = -r; z <= r; z++)
            {
                for (int y = 0; y < height; y++)
                {
                    set(x, y, z, cell);
                }
            }
            return this;
        }

        @Override
        public Cell cell(int x, int y, int z)
        {
            Cell cell = cells.get(new P(x, y, z));
            return cell != null ? cell : y < 0 ? ground : air;
        }
    }

    private static Optional<Route> plan(World world, P goal, int places)
    {
        return RoutePlanner.plan(world, new P(0, 0, 0), p -> p.equals(goal), goal.x() + 0.5, goal.y(), goal.z() + 0.5,
                new RoutePlanner.Limits(20_000, places, 24));
    }

    @Test
    void walksOnFlatGroundWithoutChangingAnything()
    {
        Route route = plan(new World(), new P(5, 0, 0), 0).orElseThrow();
        assertEquals(5, route.actions().size());
        assertEquals(0, route.breaks());
        assertEquals(0, route.places());
        assertTrue(route.actions().stream().allMatch(a -> a.move() == Move.WALK));
    }

    @Test
    void goesThroughADoorInsteadOfBreakingTheWall()
    {
        World world = new World().wall(3, 20, 3, Cell.solid(10));
        world.set(3, 0, 0, Cell.DOOR).set(3, 1, 0, Cell.DOOR);
        Route route = plan(world, new P(6, 0, 0), 0).orElseThrow();
        assertEquals(0, route.breaks());
        assertTrue(route.actions().stream().anyMatch(a -> a.to().equals(new P(3, 0, 0))));
    }

    @Test
    void prefersAShortDetourOverTunnelling()
    {
        World world = new World().wall(3, 20, 3, Cell.solid(10));
        world.set(3, 0, 2, Cell.AIR).set(3, 1, 2, Cell.AIR); // a gap two blocks to the side
        Route route = plan(world, new P(6, 0, 0), 0).orElseThrow();
        assertEquals(0, route.breaks());
    }

    @Test
    void tunnelsThroughAWallWithNoWayAround()
    {
        World world = new World().wall(3, 30, 4, Cell.solid(10));
        Route route = plan(world, new P(6, 0, 0), 0).orElseThrow();
        assertEquals(2, route.breaks(), "breaks the feet and head blocks of one opening");
    }

    @Test
    void givesUpOnAProtectedWallWithoutBlocksToClimb()
    {
        World world = new World().wall(3, 30, 4, Cell.solid(-1));
        assertTrue(plan(world, new P(6, 0, 0), 0).isPresent(), "tunnels under it through breakable ground");
        world.ground = Cell.solid(-1);
        assertTrue(plan(world, new P(6, 0, 0), 0).isEmpty());
    }

    @Test
    void stepsUpOneBlockWithoutBuilding()
    {
        World world = new World().set(1, 0, 0, Cell.solid(10));
        Route route = plan(world, new P(1, 1, 0), 0).orElseThrow();
        assertEquals(Move.STEP_UP, route.actions().get(route.actions().size() - 1).move());
        assertEquals(0, route.places());
    }

    @Test
    void buildsUpToALedgeTwoBlocksHigh()
    {
        // An unbreakable ledge two blocks high; the goal stands on top of it.
        World world = new World();
        for (int x = 2; x <= 6; x++)
        {
            for (int z = -30; z <= 30; z++)
            {
                world.set(x, 0, z, Cell.solid(-1)).set(x, 1, z, Cell.solid(-1));
            }
        }
        assertTrue(plan(world, new P(3, 2, 0), 0).isEmpty(), "unreachable without blocks to place");
        Route route = plan(world, new P(3, 2, 0), 4).orElseThrow();
        assertTrue(route.places() >= 1 && route.places() <= 2, "places a step or pillars: " + route.places());
        assertEquals(new P(3, 2, 0), route.actions().get(route.actions().size() - 1).to());
    }

    @Test
    void bridgesAOneBlockGapOverAPit()
    {
        World world = new World();
        for (int z = -30; z <= 30; z++)
        {
            for (int y = -1; y >= -30; y--)
            {
                world.set(2, y, z, Cell.AIR); // bottomless trench at x=2
            }
        }
        world.ground = Cell.solid(-1);
        Route route = plan(world, new P(4, 0, 0), 2).orElseThrow();
        assertEquals(1, route.places());
        assertTrue(route.actions().stream().anyMatch(a -> a.place() != null && a.place().equals(new P(2, -1, a.to().z()))));
    }

    @Test
    void neverEntersOrBreaksHazards()
    {
        World world = new World().wall(3, 30, 3, Cell.HAZARD);
        Route route = plan(world, new P(6, 0, 0), 8).orElseThrow();
        for (RoutePlanner.Action a : route.actions())
        {
            assertFalse(world.cell(a.to()).kind() == RoutePlanner.Kind.HAZARD
                    || world.cell(a.to().up(1)).kind() == RoutePlanner.Kind.HAZARD, "entered a hazard: " + a);
            for (P b : a.breaks())
            {
                for (P side : List.of(b.offset(1, 0, 0), b.offset(-1, 0, 0), b.up(1), b.up(-1), b.offset(0, 0, 1), b.offset(0, 0, -1)))
                {
                    assertFalse(world.cell(side).kind() == RoutePlanner.Kind.HAZARD, "broke a block touching a hazard: " + b);
                }
            }
        }
    }

    @Test
    void dropsDownALedgeButNotIntoLava()
    {
        World world = new World();
        for (int x = 1; x <= 8; x++)
        {
            for (int z = -30; z <= 30; z++)
            {
                world.set(x, -1, z, Cell.AIR).set(x, -2, z, Cell.AIR); // the ground is two lower from x=1
            }
        }
        world.ground = Cell.solid(-1);
        Route route = plan(world, new P(4, -2, 0), 0).orElseThrow();
        assertTrue(route.actions().stream().anyMatch(a -> a.move() == Move.DROP));

        world.set(1, -3, 0, Cell.HAZARD);
        Route around = plan(world, new P(4, -2, 0), 0).orElseThrow();
        assertFalse(around.actions().stream().anyMatch(a -> a.to().equals(new P(1, -2, 0))), "landed next to lava");
    }

    @Test
    void digsDownWhenTheGoalIsBelow()
    {
        Route route = plan(new World(), new P(0, -2, 0), 0).orElseThrow();
        assertEquals(2, route.actions().size());
        assertTrue(route.actions().stream().allMatch(a -> a.move() == Move.DIG_DOWN));
    }
}
