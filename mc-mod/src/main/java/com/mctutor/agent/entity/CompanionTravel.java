package com.mctutor.agent.entity;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.AgentRegistry;
import com.mctutor.agent.skill.movement.FollowEntitySkill;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskStep;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.PortalInfo;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Keeps the companion with its owner like a player party member: when the owner changes
 * dimension (portal, /tp, mod teleporters such as waystones), a companion that was with them
 * (following, or idle within {@link #TRAVEL_RADIUS} blocks) is moved to the owner's new position
 * and keeps following. Its backpack, name, skin and memory travel with it (same entity id).
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CompanionTravel
{
    public static final double TRAVEL_RADIUS = 32.0;
    private static final Map<UUID, List<UUID>> TRAVELLING = new ConcurrentHashMap<>();

    private CompanionTravel()
    {
    }

    /** Whether a companion should go along when this player leaves its level. */
    public static boolean travelsWith(CompanionEntity companion, net.minecraft.world.entity.player.Player player)
    {
        if (!companion.isAlive() || companion.ownerId().map(player.getUUID()::equals).orElse(false) == false
                || companion.level() != player.level())
        {
            return false;
        }
        Optional<AgentTask> active = companion.brain().tasks().active();
        boolean following = active.map(task -> task.goal().startsWith("follow")).orElse(false);
        boolean idle = active.isEmpty() && companion.distanceTo(player) <= TRAVEL_RADIUS;
        return following || idle;
    }

    @SubscribeEvent
    public static void onTravel(EntityTravelToDimensionEvent event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player))
        {
            return;
        }
        List<UUID> going = new ArrayList<>();
        for (CompanionEntity companion : player.serverLevel().getEntities(AgentRegistry.COMPANION.get(), c -> true))
        {
            if (travelsWith(companion, player))
            {
                going.add(companion.getUUID());
            }
        }
        if (!going.isEmpty())
        {
            TRAVELLING.put(player.getUUID(), going);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player))
        {
            return;
        }
        List<UUID> going = TRAVELLING.remove(player.getUUID());
        ServerLevel from = player.server.getLevel(event.getFrom());
        if (going == null || from == null)
        {
            return;
        }
        for (UUID id : going)
        {
            if (from.getEntity(id) instanceof CompanionEntity companion)
            {
                bringTo(companion, player.serverLevel(), player.position()).ifPresent(moved -> follow(moved, player));
            }
        }
    }

    /**
     * Moves a companion to a position, across dimensions if needed. Returns the companion at its
     * destination (a new entity object with the same id after a dimension change).
     */
    public static Optional<CompanionEntity> bringTo(CompanionEntity companion, ServerLevel level, Vec3 pos)
    {
        if (companion.level() == level)
        {
            companion.getNavigation().stop();
            companion.teleportTo(pos.x, pos.y, pos.z);
            return Optional.of(companion);
        }
        companion.brain().tasks().cancelAll("changing dimension");
        Entity moved = companion.changeDimension(level, new ITeleporter()
        {
            @Override
            public PortalInfo getPortalInfo(Entity entity, ServerLevel destWorld, Function<ServerLevel, PortalInfo> defaultPortalInfo)
            {
                return new PortalInfo(pos, Vec3.ZERO, entity.getYRot(), entity.getXRot());
            }

            @Override
            public boolean isVanilla()
            {
                return false;
            }

            @Override
            public boolean playTeleportSound(ServerPlayer player, ServerLevel sourceWorld, ServerLevel destWorld)
            {
                return false;
            }
        });
        return moved instanceof CompanionEntity arrived ? Optional.of(arrived) : Optional.empty();
    }

    private static void follow(CompanionEntity companion, ServerPlayer player)
    {
        companion.brain().tasks().submit(AgentTask.single("follow " + player.getGameProfile().getName(),
                AgentTask.PRIORITY_NORMAL, TaskStep.once(new FollowEntitySkill(player, 3.0, false))).openEnded(), true);
    }
}
