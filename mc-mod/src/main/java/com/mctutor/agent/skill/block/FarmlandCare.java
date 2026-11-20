package com.mctutor.agent.skill.block;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The companion never tramples farmland (and the crop on it) when it hops onto a field. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FarmlandCare
{
    private FarmlandCare()
    {
    }

    @SubscribeEvent
    public static void onTrample(BlockEvent.FarmlandTrampleEvent event)
    {
        if (event.getEntity() instanceof CompanionEntity)
        {
            event.setCanceled(true);
        }
    }
}
