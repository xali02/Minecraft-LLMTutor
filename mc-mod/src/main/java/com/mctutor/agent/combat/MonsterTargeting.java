package com.mctutor.agent.combat;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Makes hostile monsters treat the companion like a player target, so it is attacked by monsters
 * as the companion design requires. Vanilla monsters only target players and villagers otherwise.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MonsterTargeting
{
    private MonsterTargeting()
    {
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event)
    {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Monster monster)
        {
            monster.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(monster, CompanionEntity.class, true));
        }
    }
}
