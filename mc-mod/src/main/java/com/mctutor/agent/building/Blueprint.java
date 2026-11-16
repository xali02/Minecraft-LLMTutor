package com.mctutor.agent.building;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A structure as an ordered list of block placements relative to an origin (its lowest north-west
 * corner). Built from generators ({@link #house}, {@link #box}) or parsed from a layered JSON
 * description, so new building types need no new behaviour - only a new blueprint.
 */
public record Blueprint(String name, List<Placement> placements)
{
    /** {@code phase} orders work: 0 floor/walls bottom-up, 1 roof, 2 fittings like doors. */
    public record Placement(BlockPos offset, BlockState state, int phase)
    {
    }

    public Blueprint
    {
        placements = placements.stream()
                .sorted(Comparator.comparingInt(Placement::phase).thenComparingInt(p -> p.offset().getY()))
                .toList();
    }

    /** Items needed, counting a door once for its two halves. */
    public Map<Item, Integer> materials()
    {
        Map<Item, Integer> needs = new LinkedHashMap<>();
        for (Placement placement : placements)
        {
            if (isUpperDoorHalf(placement.state()))
            {
                continue;
            }
            needs.merge(placement.state().getBlock().asItem(), 1, Integer::sum);
        }
        return needs;
    }

    static boolean isUpperDoorHalf(BlockState state)
    {
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER;
    }

    /**
     * A simple house: a floor, walls of {@code height} with a door in the middle of the south wall,
     * and a flat roof. Width and depth are outer sizes (at least 3).
     */
    public static Blueprint house(int width, int depth, int height, Block material, Block door)
    {
        width = Math.max(3, width);
        depth = Math.max(3, depth);
        height = Math.max(2, height);
        List<Placement> out = new ArrayList<>();
        BlockState block = material.defaultBlockState();
        int doorX = width / 2;
        int doorZ = depth - 1;
        for (int x = 0; x < width; x++)
        {
            for (int z = 0; z < depth; z++)
            {
                out.add(new Placement(new BlockPos(x, 0, z), block, 0));
                out.add(new Placement(new BlockPos(x, height + 1, z), block, 1));
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                for (int y = 1; y <= height && edge; y++)
                {
                    boolean doorway = x == doorX && z == doorZ && y <= 2;
                    if (!doorway)
                    {
                        out.add(new Placement(new BlockPos(x, y, z), block, 0));
                    }
                }
            }
        }
        BlockState lower = door.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        out.add(new Placement(new BlockPos(doorX, 1, doorZ), lower, 2));
        out.add(new Placement(new BlockPos(doorX, 2, doorZ), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2));
        return new Blueprint("house " + width + "x" + depth + "x" + height, out);
    }

    /** A solid or hollow box (walls, platforms, towers). */
    public static Blueprint box(int width, int depth, int height, Block material, boolean hollow)
    {
        List<Placement> out = new ArrayList<>();
        for (int y = 0; y < height; y++)
        {
            for (int x = 0; x < width; x++)
            {
                for (int z = 0; z < depth; z++)
                {
                    boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                    if (!hollow || edge)
                    {
                        out.add(new Placement(new BlockPos(x, y, z), material.defaultBlockState(), 0));
                    }
                }
            }
        }
        return new Blueprint((hollow ? "hollow " : "") + "box " + width + "x" + depth + "x" + height, out);
    }

    /**
     * Parses {@code {"name": "...", "palette": {"P": "minecraft:oak_planks"}, "layers": [["PPP", "P.P"], ...]}}:
     * layers go bottom-up, each a list of rows along z, each character a block along x; '.' or ' ' is empty.
     */
    public static Blueprint parse(String json)
    {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        Map<Character, BlockState> palette = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("palette").entrySet())
        {
            if (entry.getKey().length() != 1)
            {
                throw new IllegalArgumentException("palette keys must be single characters: " + entry.getKey());
            }
            ResourceLocation id = new ResourceLocation(entry.getValue().getAsString());
            if (!ForgeRegistries.BLOCKS.containsKey(id))
            {
                throw new IllegalArgumentException("unknown block " + id);
            }
            palette.put(entry.getKey().charAt(0), ForgeRegistries.BLOCKS.getValue(id).defaultBlockState());
        }
        List<Placement> out = new ArrayList<>();
        JsonArray layers = root.getAsJsonArray("layers");
        for (int y = 0; y < layers.size(); y++)
        {
            JsonArray rows = layers.get(y).getAsJsonArray();
            for (int z = 0; z < rows.size(); z++)
            {
                String row = rows.get(z).getAsString();
                for (int x = 0; x < row.length(); x++)
                {
                    char c = row.charAt(x);
                    if (c == '.' || c == ' ')
                    {
                        continue;
                    }
                    BlockState state = palette.get(c);
                    if (state == null)
                    {
                        throw new IllegalArgumentException("character '" + c + "' is not in the palette");
                    }
                    out.add(new Placement(new BlockPos(x, y, z), state, 0));
                }
            }
        }
        if (out.isEmpty())
        {
            throw new IllegalArgumentException("blueprint has no blocks");
        }
        return new Blueprint(root.has("name") ? root.get("name").getAsString() : "custom", out);
    }

    public static Blueprint woodenHouse()
    {
        return house(5, 5, 3, Blocks.OAK_PLANKS, Blocks.OAK_DOOR);
    }
}
