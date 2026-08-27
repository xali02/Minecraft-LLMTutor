package com.mctutor.client.context.blockentity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Scans loaded chunks around a center position for block entities and adapts them
 * into capped {@link BlockEntitySnapshot}s for context transmission.
 *
 * <p>The scan region is an axis-aligned box, not a sphere or a cube: the vertical extent is
 * deliberately shallower than the horizontal one. Uses {@link LevelChunk#getBlockEntities()}
 * on client-loaded chunks only. Hard limits keep context size bounded near large storage areas.
 *
 * <p><b>Threading:</b> all methods must be called on the client main (render) thread.
 * {@link LevelChunk#getBlockEntities()} exposes a plain {@code HashMap} owned by that
 * thread, so iterating it from an async task risks {@link java.util.ConcurrentModificationException}
 * or reading half-updated state.
 */
public final class BlockEntityScanner
{
    /** Default half-extent on the X and Z axes, i.e. a 20x20 footprint. */
    public static final int DEFAULT_HORIZONTAL_RADIUS = 10;

    /**
     * Default half-extent on the Y axis, i.e. 10 blocks tall. Kept smaller than the
     * horizontal extent: a player cares about the room they are standing in, not the
     * storage floor above or the cave below.
     */
    public static final int DEFAULT_VERTICAL_RADIUS = 5;

    /** Maximum snapshots included in one context payload. */
    public static final int MAX_SNAPSHOTS = 24;

    private BlockEntityScanner()
    {
    }

    /**
     * Scans the default 20x20x10 box around {@code center}, capped at {@link #MAX_SNAPSHOTS}.
     *
     * <p>Must be called on the client main thread; iterating chunk block-entity maps
     * off-thread risks {@link java.util.ConcurrentModificationException}.
     */
    public static List<BlockEntitySnapshot> scan(Level level, BlockPos center, AdapterRegistry registry)
    {
        return scan(level, center, DEFAULT_HORIZONTAL_RADIUS, DEFAULT_VERTICAL_RADIUS, MAX_SNAPSHOTS, registry);
    }

    /**
     * Collects every block entity inside an axis-aligned box centred on {@code center},
     * nearest first, up to {@code maxCount}.
     *
     * <p>Must be called on the client main thread; iterating chunk block-entity maps
     * off-thread risks {@link java.util.ConcurrentModificationException}.
     *
     * @param level             client (or integrated) level with loaded chunks
     * @param center            scan origin (usually the player block position)
     * @param horizontalRadius  inclusive half-extent on X and Z, in blocks
     * @param verticalRadius    inclusive half-extent on Y, in blocks
     * @param maxCount          hard cap on returned snapshots (nearest first)
     * @param registry          adapter resolution chain
     */
    public static List<BlockEntitySnapshot> scan(
            Level level,
            BlockPos center,
            int horizontalRadius,
            int verticalRadius,
            int maxCount,
            AdapterRegistry registry)
    {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(center, "center");
        Objects.requireNonNull(registry, "registry");
        if (horizontalRadius < 0 || verticalRadius < 0)
        {
            throw new IllegalArgumentException("radii must be >= 0");
        }
        if (maxCount < 0)
        {
            throw new IllegalArgumentException("maxCount must be >= 0");
        }
        if (maxCount == 0)
        {
            return List.of();
        }

        int minChunkX = (center.getX() - horizontalRadius) >> 4;
        int maxChunkX = (center.getX() + horizontalRadius) >> 4;
        int minChunkZ = (center.getZ() - horizontalRadius) >> 4;
        int maxChunkZ = (center.getZ() + horizontalRadius) >> 4;

        List<Candidate> candidates = new ArrayList<>();

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
        {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
            {
                if (!level.hasChunk(chunkX, chunkZ))
                {
                    continue;
                }
                LevelChunk chunk = level.getChunk(chunkX, chunkZ);
                for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet())
                {
                    BlockPos pos = entry.getKey();
                    if (!isInsideBox(center, pos, horizontalRadius, verticalRadius))
                    {
                        continue;
                    }
                    candidates.add(new Candidate(pos, entry.getValue(), squaredDistance(center, pos)));
                }
            }
        }

        candidates.sort(Comparator.comparingInt(Candidate::distance).thenComparing(c -> c.pos.asLong()));

        List<BlockEntitySnapshot> snapshots = new ArrayList<>(Math.min(maxCount, candidates.size()));
        for (Candidate candidate : candidates)
        {
            if (snapshots.size() >= maxCount)
            {
                break;
            }
            BlockEntityAdapter adapter = registry.resolve(candidate.blockEntity);
            snapshots.add(adapter.toSnapshot(candidate.blockEntity));
        }
        return List.copyOf(snapshots);
    }

    private static boolean isInsideBox(BlockPos center, BlockPos pos, int horizontalRadius, int verticalRadius)
    {
        return Math.abs(pos.getX() - center.getX()) <= horizontalRadius
                && Math.abs(pos.getZ() - center.getZ()) <= horizontalRadius
                && Math.abs(pos.getY() - center.getY()) <= verticalRadius;
    }

    /** Squared to keep the ordering exact and integer-only. */
    private static int squaredDistance(BlockPos a, BlockPos b)
    {
        int dx = a.getX() - b.getX();
        int dy = a.getY() - b.getY();
        int dz = a.getZ() - b.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    private record Candidate(BlockPos pos, BlockEntity blockEntity, int distance)
    {
    }
}
