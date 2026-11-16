package com.mctutor.client;

import com.mctutor.MCTutorMod;
import com.mctutor.client.screen.CompanionSettingsScreen;
import com.mctutor.client.voice.VoiceInput;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Key bindings (settings screen, push-to-talk) and the {@code /mctutor config} client command. */
public final class ClientKeys
{
    public static final String CATEGORY = "key.categories.mctutor";
    public static final KeyMapping OPEN_SETTINGS = new KeyMapping("key.mctutor.settings", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY);
    public static final KeyMapping PUSH_TO_TALK = new KeyMapping("key.mctutor.push_to_talk", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);

    private static boolean openRequested;
    private static boolean wasHeld;

    private ClientKeys()
    {
    }

    @Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus
    {
        private ModBus()
        {
        }

        @SubscribeEvent
        public static void onRegisterKeys(RegisterKeyMappingsEvent event)
        {
            event.register(OPEN_SETTINGS);
            event.register(PUSH_TO_TALK);
        }
    }

    @Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeBus
    {
        private ForgeBus()
        {
        }

        @SubscribeEvent
        public static void onClientCommands(RegisterClientCommandsEvent event)
        {
            event.getDispatcher().register(Commands.literal("mctutor").then(Commands.literal("config").executes(ctx ->
            {
                // The chat screen is still closing while the command runs; open on the next tick.
                openRequested = true;
                return 1;
            })));
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event)
        {
            if (event.phase != TickEvent.Phase.END)
            {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_SETTINGS.consumeClick())
            {
                openRequested = true;
            }
            if (openRequested && mc.screen == null)
            {
                openRequested = false;
                mc.setScreen(new CompanionSettingsScreen(null));
            }
            boolean held = PUSH_TO_TALK.isDown() && mc.screen == null && mc.player != null;
            if (held && !wasHeld)
            {
                VoiceInput.start();
            }
            else if (!held && VoiceInput.recording())
            {
                VoiceInput.stop();
            }
            wasHeld = held;
        }
    }
}
