package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The GameTest server reuses its saved world, and companions never despawn, so companions left
 * by earlier runs would load into new test arenas and pick up the items tests are counting. On
 * the GameTest server only, companions loaded from disk are dropped.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GameTestWorldHygiene
{
    private GameTestWorldHygiene()
    {
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event)
    {
        if (event.loadedFromDisk() && event.getEntity() instanceof CompanionEntity
                && event.getLevel().getServer() instanceof GameTestServer)
        {
            event.setCanceled(true);
        }
    }
}
