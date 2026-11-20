package com.mctutor.agent.zone;

import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.memory.CompanionMemory;
import com.mctutor.agent.memory.MemoryStore;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * {@link ZonePolicy} applied to the live world for one companion: reads its zones, mode and
 * remembered places, and for {@link ZonePolicy.Verdict#CHECK_BUILT} looks for player-made blocks
 * (planks, glass, doors, beds, containers...) within {@link #BUILT_RADIUS} of the spot. Built
 * checks are cached, so one instance should serve one planning pass.
 */
public final class ZoneRules
{
    /** A spot this close to a player-made block counts as part of a build. */
    public static final int BUILT_RADIUS = 2;

    private final Level level;
    private final String dimension;
    private final ZonePolicy.Mode mode;
    private final List<ZonePolicy.Zone> zones;
    private final List<ZonePolicy.Landmark> landmarks;
    private final Long2BooleanOpenHashMap artificial = new Long2BooleanOpenHashMap();

    public ZoneRules(Level level, ZonePolicy.Mode mode, List<ZonePolicy.Zone> zones, List<ZonePolicy.Landmark> landmarks)
    {
        this.level = level;
        this.dimension = level.dimension().location().toString();
        this.mode = mode;
        this.zones = List.copyOf(zones);
        this.landmarks = List.copyOf(landmarks);
    }

    public static ZoneRules of(CompanionEntity companion)
    {
        CompanionMemory memory = MemoryStore.of(companion);
        return new ZoneRules(companion.level(), memory.zoneMode(), memory.zoneList(), memory.landmarks());
    }

    public ZonePolicy.Mode mode()
    {
        return mode;
    }

    /** May the companion break or place a block here on its own initiative (to get somewhere)? */
    public boolean mayModify(BlockPos pos)
    {
        return switch (ZonePolicy.modify(mode, zones, landmarks, dimension, pos.getX(), pos.getY(), pos.getZ()))
        {
            case ALLOW -> true;
            case DENY -> false;
            case CHECK_BUILT -> !nearBuilt(pos);
        };
    }

    /** May the companion mine a block the player asked for here? */
    public boolean mayHarvest(BlockPos pos)
    {
        return ZonePolicy.mayHarvest(mode, zones, landmarks, dimension, pos.getX(), pos.getY(), pos.getZ());
    }

    /** Why {@link #mayModify} refused, for messages. */
    public String whyRestricted(BlockPos pos)
    {
        return ZonePolicy.zoneAt(zones, dimension, pos.getX(), pos.getY(), pos.getZ())
                .map(zone -> "inside zone '" + zone.name() + "'")
                .orElse(switch (mode)
                {
                    case STRICT -> "zone mode is strict";
                    case FREE -> "allowed";
                    case AUTO -> ZonePolicy.nearLandmark(landmarks, dimension, pos.getX(), pos.getY(), pos.getZ())
                            ? "near a remembered place" : "next to player-built blocks";
                });
    }

    boolean nearBuilt(BlockPos pos)
    {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -BUILT_RADIUS; dx <= BUILT_RADIUS; dx++)
        {
            for (int dy = -BUILT_RADIUS; dy <= BUILT_RADIUS; dy++)
            {
                for (int dz = -BUILT_RADIUS; dz <= BUILT_RADIUS; dz++)
                {
                    cursor.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    long key = cursor.asLong();
                    boolean made;
                    if (artificial.containsKey(key))
                    {
                        made = artificial.get(key);
                    }
                    else
                    {
                        made = isPlayerMade(level, cursor);
                        artificial.put(key, made);
                    }
                    if (made)
                    {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Blocks that do not generate in the wild on their own (structures count as someone's build too). */
    public static boolean isPlayerMade(Level level, BlockPos pos)
    {
        BlockState state = level.getBlockState(pos);
        if (state.isAir())
        {
            return false;
        }
        if (state.hasBlockEntity())
        {
            return true;
        }
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS) || state.is(BlockTags.DOORS)
                || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES)
                || state.is(BlockTags.WALLS) || state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS)
                || state.is(BlockTags.CANDLES) || state.is(BlockTags.FLOWER_POTS) || state.is(BlockTags.RAILS)
                || state.is(BlockTags.BUTTONS) || state.is(BlockTags.PRESSURE_PLATES)
                || state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES))
        {
            return true;
        }
        if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.LANTERN) || state.is(Blocks.LADDER)
                || state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.BRICKS) || state.is(Blocks.STONE_BRICKS)
                || state.is(Blocks.SCAFFOLDING) || state.is(Blocks.HAY_BLOCK) || state.is(Blocks.FARMLAND)
                || state.is(Blocks.DIRT_PATH) || state.is(Blocks.GLOWSTONE) || state.is(Blocks.SEA_LANTERN))
        {
            return true;
        }
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (id == null)
        {
            return false;
        }
        String path = id.getPath();
        return path.startsWith("stripped_") || path.endsWith("_concrete") || path.endsWith("_bricks")
                || path.startsWith("polished_") || path.startsWith("smooth_") || path.startsWith("cut_")
                || path.startsWith("chiseled_") || path.endsWith("_glazed_terracotta");
    }
}
