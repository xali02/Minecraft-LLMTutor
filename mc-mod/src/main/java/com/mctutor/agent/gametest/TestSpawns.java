package com.mctutor.agent.gametest;

import com.mctutor.agent.AgentRegistry;
import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Spawns test entities using the same coordinate frame as {@link GameTestHelper#absolutePos}.
 * In 1.20.1 {@code GameTestHelper.spawn} places entities one block lower than blocks set at the
 * same relative position, which would bury them in the arena floor.
 */
public final class TestSpawns
{
    private TestSpawns()
    {
    }

    public static Vec3 feetAt(GameTestHelper helper, BlockPos relative)
    {
        return Vec3.atBottomCenterOf(helper.absolutePos(relative));
    }

    public static <E extends Entity> E spawn(GameTestHelper helper, EntityType<E> type, BlockPos relative)
    {
        E entity = type.create(helper.getLevel());
        if (entity == null)
        {
            throw new IllegalStateException("could not create " + type);
        }
        Vec3 at = feetAt(helper, relative);
        entity.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        if (entity instanceof Mob mob)
        {
            mob.setPersistenceRequired();
        }
        helper.getLevel().addFreshEntity(entity);
        return entity;
    }

    public static CompanionEntity companion(GameTestHelper helper, BlockPos relative)
    {
        return spawn(helper, AgentRegistry.COMPANION.get(), relative);
    }
}
