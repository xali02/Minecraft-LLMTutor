package com.mctutor.client.knowledge;

import com.mctutor.MCTutorMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Starts loading the knowledge pack as soon as the player joins a world, so the first question
 * does not wait on it.
 *
 * <p>Hooked at login rather than mod setup only because that is when the player can start asking;
 * reading the pack itself needs nothing from the game.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class KnowledgeWarmup
{
    private KnowledgeWarmup()
    {
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event)
    {
        KnowledgeAccess.warmInBackground();
    }
}
