package com.mctutor.client.context.blockentity;

import com.mctutor.client.context.InventoryEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Short-term store of container contents the player has actually seen.
 *
 * <p>The client never receives block-entity inventories through chunk data (Forge docs,
 * "Block Entities &rarr; Synchronizing the Data to the Client"), so the only honest source is
 * the moment the player had the container open and the server filled the menu slots. This
 * cache keeps those readings just long enough to be useful in the next few questions.
 *
 * <p>Entries are keyed by dimension and packed {@link BlockPos}: block positions repeat across
 * dimensions, and a nether coordinate must never answer for an overworld chest.
 *
 * <p>Readings are point-in-time, never live. Callers must propagate the age so consumers can
 * discount stale data; the cache refuses to answer at all once an entry passes its TTL.
 *
 * <p><b>Threading:</b> client main thread only, matching the screen events that write it and
 * the context collection that reads it.
 */
public final class ContainerObservationCache
{
    /** Beyond this age an observation is treated as never made. */
    public static final long DEFAULT_TTL_MILLIS = 5L * 60L * 1000L;

    /** Bounds memory in large storage bases; the oldest observation is evicted first. */
    public static final int DEFAULT_CAPACITY = 64;

    private final long ttlMillis;
    private final int capacity;

    /** Insertion-ordered, so the eldest entry is the oldest observation. */
    private final Map<Key, Observation> observations = new LinkedHashMap<>();

    public ContainerObservationCache()
    {
        this(DEFAULT_TTL_MILLIS, DEFAULT_CAPACITY);
    }

    public ContainerObservationCache(long ttlMillis, int capacity)
    {
        if (ttlMillis <= 0)
        {
            throw new IllegalArgumentException("ttlMillis must be > 0");
        }
        if (capacity <= 0)
        {
            throw new IllegalArgumentException("capacity must be > 0");
        }
        this.ttlMillis = ttlMillis;
        this.capacity = capacity;
    }

    /**
     * Records what the player just saw. Re-observing a position replaces the previous reading
     * and makes it the freshest entry.
     *
     * @param totalStacks non-empty slot count, which may exceed {@code contents.size()}
     *                    once the caller has capped the list
     */
    public void record(
            String dimension,
            BlockPos pos,
            List<InventoryEntry> contents,
            int totalStacks,
            long nowMillis)
    {
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(contents, "contents");

        Key key = new Key(dimension, pos.asLong());
        observations.remove(key);
        observations.put(key, new Observation(List.copyOf(contents), totalStacks, nowMillis));

        dropExpired(nowMillis);
        dropOverflow();
    }

    /**
     * @return the observation for this position, or {@code null} when nothing was ever seen
     *         there or the reading has expired
     */
    public Observation find(String dimension, BlockPos pos, long nowMillis)
    {
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(pos, "pos");

        Key key = new Key(dimension, pos.asLong());
        Observation observation = observations.get(key);
        if (observation == null)
        {
            return null;
        }
        if (isExpired(observation, nowMillis))
        {
            observations.remove(key);
            return null;
        }
        return observation;
    }

    /**
     * Convenience lookup that derives the dimension from the block entity's level.
     *
     * @return the observation, or {@code null} when unknown, expired, or the entity has no level
     */
    public Observation find(BlockEntity blockEntity, long nowMillis)
    {
        Objects.requireNonNull(blockEntity, "blockEntity");
        Level level = blockEntity.getLevel();
        if (level == null)
        {
            return null;
        }
        return find(level.dimension().location().toString(), blockEntity.getBlockPos(), nowMillis);
    }

    /** Drops everything; call when leaving a world, since positions are no longer meaningful. */
    public void clear()
    {
        observations.clear();
    }

    public int size()
    {
        return observations.size();
    }

    private boolean isExpired(Observation observation, long nowMillis)
    {
        return nowMillis - observation.observedAtMillis() >= ttlMillis;
    }

    private void dropExpired(long nowMillis)
    {
        Iterator<Observation> iterator = observations.values().iterator();
        while (iterator.hasNext())
        {
            if (isExpired(iterator.next(), nowMillis))
            {
                iterator.remove();
            }
        }
    }

    private void dropOverflow()
    {
        Iterator<Key> iterator = observations.keySet().iterator();
        while (observations.size() > capacity && iterator.hasNext())
        {
            iterator.next();
            iterator.remove();
        }
    }

    /**
     * One point-in-time reading.
     *
     * @param observedAtMillis wall-clock time of the reading; the age is derived at render time
     */
    public record Observation(List<InventoryEntry> contents, int totalStacks, long observedAtMillis)
    {
        public Observation
        {
            contents = List.copyOf(contents);
        }

        public long ageMillis(long nowMillis)
        {
            return Math.max(0L, nowMillis - observedAtMillis);
        }
    }

    private record Key(String dimension, long packedPos)
    {
    }
}
