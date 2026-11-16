package com.mctutor.agent.building;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.List;

/**
 * InspectStructure: compares a blueprint with the live world. A placement matches when the block
 * is the same and every property the blueprint sets (facing, half...) has the same value.
 */
public final class StructureInspector
{
    public record Mismatch(BlockPos pos, BlockState expected, BlockState actual)
    {
    }

    public record Report(int total, List<Mismatch> mismatches)
    {
        public boolean complete()
        {
            return mismatches.isEmpty();
        }

        public int correct()
        {
            return total - mismatches.size();
        }

        @Override
        public String toString()
        {
            return correct() + "/" + total + " blocks correct" + (mismatches.isEmpty() ? "" : ", first wrong at "
                    + mismatches.get(0).pos().toShortString() + " (" + mismatches.get(0).actual().getBlock().getName().getString() + ")");
        }
    }

    private StructureInspector()
    {
    }

    public static Report inspect(Level level, Blueprint blueprint, BlockPos origin)
    {
        List<Mismatch> wrong = new ArrayList<>();
        for (Blueprint.Placement placement : blueprint.placements())
        {
            BlockPos pos = origin.offset(placement.offset());
            BlockState actual = level.getBlockState(pos);
            if (!matches(placement.state(), actual))
            {
                wrong.add(new Mismatch(pos, placement.state(), actual));
            }
        }
        return new Report(blueprint.placements().size(), List.copyOf(wrong));
    }

    static boolean matches(BlockState expected, BlockState actual)
    {
        if (!actual.is(expected.getBlock()))
        {
            return false;
        }
        for (Property<?> property : expected.getProperties())
        {
            if (property.getName().equals("open") || property.getName().equals("powered"))
            {
                continue; // a door someone opened is still the right door
            }
            if (!actual.getValue(property).equals(expected.getValue(property)))
            {
                return false;
            }
        }
        return true;
    }
}
