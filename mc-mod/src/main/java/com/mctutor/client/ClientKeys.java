package com.mctutor.client;

import com.mctutor.MCTutorMod;
import com.mctutor.client.screen.BookMemory;
import com.mctutor.client.screen.QuestScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * The quest book key binding (default K), the key that pins the current objective to the HUD (not
 * bound by default) and the quest button on the inventory screen.
 */
public final class ClientKeys
{
    public static final String CATEGORY = "key.categories.mctutor";
    public static final KeyMapping OPEN_QUESTS = new KeyMapping("key.mctutor.quests", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY);
    public static final KeyMapping TOGGLE_OBJECTIVE = new KeyMapping("key.mctutor.objective", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);

    private static Button inventoryButton;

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
            event.register(OPEN_QUESTS);
            event.register(TOGGLE_OBJECTIVE);
        }
    }

    @Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class ForgeBus
    {
        private ForgeBus()
        {
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event)
        {
            if (event.phase != TickEvent.Phase.END)
            {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_QUESTS.consumeClick())
            {
                if (mc.screen == null && mc.player != null)
                {
                    mc.setScreen(new QuestScreen(null));
                }
            }
            while (TOGGLE_OBJECTIVE.consumeClick())
            {
                BookMemory.toggleHud();
                if (mc.player != null)
                {
                    mc.player.displayClientMessage(Component.literal(BookMemory.hud() ? "Objective pinned" : "Objective unpinned"), true);
                }
            }
        }

        @SubscribeEvent
        public static void onScreenInit(ScreenEvent.Init.Post event)
        {
            if (event.getScreen() instanceof InventoryScreen inventory)
            {
                inventoryButton = Button.builder(Component.literal("Q"),
                                b -> Minecraft.getInstance().setScreen(new QuestScreen(inventory)))
                        .bounds(buttonX(inventory), inventory.getGuiTop() - 22, 20, 20)
                        .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("key.mctutor.quests")))
                        .build();
                event.addListener(inventoryButton);
            }
        }

        /** The recipe book moves the inventory sideways; keep the button on its corner. */
        @SubscribeEvent
        public static void onScreenRender(ScreenEvent.Render.Pre event)
        {
            if (event.getScreen() instanceof InventoryScreen inventory && inventoryButton != null)
            {
                inventoryButton.setX(buttonX(inventory));
            }
        }

        private static int buttonX(InventoryScreen inventory)
        {
            return inventory.getGuiLeft() + inventory.getXSize() - 20;
        }
    }
}
