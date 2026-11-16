package com.mctutor.agent.observe;

import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Localised, cached view of the companion's surroundings. Entity scans run at most every
 * {@link #ENTITY_REFRESH_TICKS} ticks within {@link #ENTITY_RADIUS}; block searches are on
 * demand, bounded by a radius, and cached results are re-validated against the live block state
 * before being returned, so a stale cache can never report a block that is gone.
 */
public final class WorldObserver
{
    public static final int ENTITY_REFRESH_TICKS = 10;
    public static final double ENTITY_RADIUS = 16.0;
    private static final int BLOCK_CACHE_TTL = 200;

    private final CompanionEntity companion;
    private long lastEntityScan;
    private boolean entitiesDirty = true;
    private List<LivingEntity> nearbyLiving = List.of();
    private final Map<String, CachedBlock> blockCache = new HashMap<>();
    private final List<BlockPos> knownHazards = new ArrayList<>();

    private record CachedBlock(BlockPos pos, long time)
    {
    }

    public WorldObserver(CompanionEntity companion)
    {
        this.companion = companion;
    }

    public void tick()
    {
        long now = companion.level().getGameTime();
        if (entitiesDirty || now - lastEntityScan >= ENTITY_REFRESH_TICKS)
        {
            lastEntityScan = now;
            entitiesDirty = false;
            AABB box = companion.getBoundingBox().inflate(ENTITY_RADIUS);
            nearbyLiving = companion.level().getEntitiesOfClass(LivingEntity.class, box,
                    entity -> entity != companion && entity.isAlive());
        }
    }

    /** Forces the next {@link #tick} to rescan entities (event-driven refresh, e.g. on damage). */
    public void invalidateEntities()
    {
        entitiesDirty = true;
    }

    public List<LivingEntity> nearbyLiving()
    {
        return nearbyLiving.stream().filter(Entity::isAlive).toList();
    }

    public List<LivingEntity> nearbyHostiles()
    {
        return nearbyLiving().stream()
                .filter(entity -> entity instanceof Enemy)
                .sorted(Comparator.comparingDouble(companion::distanceToSqr))
                .toList();
    }

    public Optional<Player> nearestPlayer()
    {
        return nearbyLiving().stream().filter(Player.class::isInstance).map(Player.class::cast)
                .min(Comparator.comparingDouble(companion::distanceToSqr));
    }

    /**
     * Nearest block matching {@code test} within {@code radius} (cube, scanned shell by shell
     * outward so the first hit is close). {@code cacheKey} names the query for caching.
     */
    public Optional<BlockPos> findNearestBlock(String cacheKey, Predicate<BlockState> test, int radius)
    {
        long now = companion.level().getGameTime();
        CachedBlock cached = blockCache.get(cacheKey);
        if (cached != null && now - cached.time() < BLOCK_CACHE_TTL
                && test.test(companion.level().getBlockState(cached.pos()))
                && cached.pos().closerToCenterThan(companion.position(), radius + 1))
        {
            return Optional.of(cached.pos());
        }
        blockCache.remove(cacheKey);
        BlockPos origin = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int r = 0; r <= radius; r++)
        {
            for (int dx = -r; dx <= r; dx++)
            {
                for (int dy = -r; dy <= r; dy++)
                {
                    for (int dz = -r; dz <= r; dz++)
                    {
                        if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) != r)
                        {
                            continue;
                        }
                        BlockPos pos = origin.offset(dx, dy, dz);
                        if (!companion.level().isLoaded(pos) || !test.test(companion.level().getBlockState(pos)))
                        {
                            continue;
                        }
                        double dist = pos.distSqr(origin);
                        if (dist < bestDist)
                        {
                            bestDist = dist;
                            best = pos.immutable();
                        }
                    }
                }
            }
            if (best != null && Math.sqrt(bestDist) <= r)
            {
                break;
            }
        }
        if (best != null)
        {
            blockCache.put(cacheKey, new CachedBlock(best, now));
        }
        return Optional.ofNullable(best);
    }

    /** All matching blocks within {@code radius}, nearest first, capped at {@code limit}. */
    public List<BlockPos> findBlocks(Predicate<BlockState> test, int radius, int limit)
    {
        BlockPos origin = companion.blockPosition();
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-radius, -radius, -radius),
                origin.offset(radius, radius, radius)))
        {
            if (companion.level().isLoaded(pos) && test.test(companion.level().getBlockState(pos)))
            {
                found.add(pos.immutable());
            }
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(origin)));
        return found.size() > limit ? List.copyOf(found.subList(0, limit)) : found;
    }

    public void rememberHazard(BlockPos pos)
    {
        if (!knownHazards.contains(pos))
        {
            knownHazards.add(pos.immutable());
            if (knownHazards.size() > 64)
            {
                knownHazards.remove(0);
            }
        }
    }

    public List<BlockPos> knownHazards()
    {
        return List.copyOf(knownHazards);
    }

    /** Compact text snapshot of the observed state, used for status output and LLM prompts. */
    public String describe()
    {
        StringBuilder out = new StringBuilder();
        BlockPos pos = companion.blockPosition();
        out.append("companion at ").append(pos.toShortString())
                .append(" in ").append(companion.level().dimension().location())
                .append(", health ").append(Math.round(companion.getHealth())).append('/')
                .append(Math.round(companion.getMaxHealth()));
        companion.owner().ifPresent(owner -> out.append("; owner at ").append(owner.blockPosition().toShortString())
                .append(" (").append(Math.round(owner.distanceTo(companion))).append(" blocks away)"));
        List<LivingEntity> hostiles = nearbyHostiles();
        if (!hostiles.isEmpty())
        {
            out.append("; hostiles: ");
            hostiles.stream().limit(6).forEach(mob -> out.append(mob.getType().toShortString())
                    .append('@').append(Math.round(mob.distanceTo(companion))).append("m "));
        }
        if (!knownHazards.isEmpty())
        {
            out.append("; known hazards: ").append(knownHazards.size());
        }
        return out.toString().trim();
    }
}
