package com.mctutor.client.command;
import com.mctutor.client.context.ContextSerializer;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.logging.LogUtils;
import com.mctutor.MCTutorMod;
import com.mctutor.client.context.ContextCollector;
import com.mctutor.client.context.GameContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Temporary client-only debug command for verifying {@link ContextCollector}.
 * Remove or disable before release milestones.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class DebugClientCommands
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String COMMAND_NAME = "mctutordebug";

    private DebugClientCommands()
    {
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event)
    {
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher)
    {
        dispatcher.register(
                Commands.literal(COMMAND_NAME)
                        .executes(ctx -> runDebugCollect(ctx.getSource()))
        );
    }

    private static int runDebugCollect(CommandSourceStack source)
    {
        GameContext context = ContextCollector.collect();

        if (context == null)
        {
            Component message = Component.literal("[MCTutor] No player/world available (join a world first).");
            source.sendFailure(message);
            LOGGER.warn("mctutordebug: collect() returned null");
            return 0;
        }

        // String summary = context.toString();
        // source.sendSuccess(() -> Component.literal("[MCTutor] " + summary), false);
        // LOGGER.info("mctutordebug: {}", summary);

        String json = ContextSerializer.serialize(context);
        source.sendSuccess(() -> Component.literal("[MCTutor] context JSON logged (see latest.log)"), false);
        LOGGER.info("mctutordebug context json: {}", json);
        return 1;
    }
}
