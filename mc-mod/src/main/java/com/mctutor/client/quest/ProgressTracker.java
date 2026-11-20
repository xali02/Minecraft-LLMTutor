package com.mctutor.client.quest;

import com.mctutor.MCTutorMod;
import com.mctutor.client.context.activity.ActivityEvent;
import com.mctutor.client.context.activity.ActivityRecorder;
import com.mctutor.client.context.advancement.AdvancementCollector;
import com.mctutor.quest.ProgressEvaluator;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks quests once a second on the client: the inventory, earned advancements and the current
 * dimension, plus crafted items, used blocks and killed creatures from the activity log (and
 * the crafting event directly). A completed quest shows a toast; its children unlock through
 * their prerequisites.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ProgressTracker
{
    static final int CHECK_TICKS = 20;
    private static final Set<String> crafted = new HashSet<>();
    private static final Set<String> used = new HashSet<>();
    private static final Set<String> killed = new HashSet<>();
    private static final Set<String> visited = new HashSet<>();
    private static long lastEventMillis;
    private static int ticks;

    private ProgressTracker()
    {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || ++ticks % CHECK_TICKS != 0)
        {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || QuestClient.graph().isEmpty())
        {
            return;
        }
        check(mc, QuestClient.graph().get());
    }

    /** The crafting event fires on the client too, so crafting counts in multiplayer. */
    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event)
    {
        if (event.getEntity().level().isClientSide() && !event.getCrafting().isEmpty())
        {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(event.getCrafting().getItem());
            if (id != null)
            {
                crafted.add(id.toString());
            }
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event)
    {
        crafted.clear();
        used.clear();
        killed.clear();
        visited.clear();
    }

    static void check(Minecraft mc, QuestGraph graph)
    {
        readActivity();
        visited.add(mc.level.dimension().location().toString());
        ProgressEvaluator.Observation seen = new ProgressEvaluator.Observation(inventory(mc.player.getInventory()),
                Set.copyOf(AdvancementCollector.collectCompleted(4096)), visited, crafted, used, killed);
        List<Quest> done = ProgressEvaluator.newlyDone(graph, QuestClient.progress(), seen);
        for (Quest quest : done)
        {
            if (QuestClient.complete(quest))
            {
                mc.getToasts().addToast(QuestToast.completed(quest.title(), quest.icon()));
            }
        }
        // Single-use facts are spent once checked against the current graph.
        crafted.clear();
        used.clear();
        killed.clear();
    }

    private static void readActivity()
    {
        long newest = lastEventMillis;
        for (ActivityEvent event : ActivityRecorder.log().snapshot())
        {
            if (event.timestampMillis() <= lastEventMillis)
            {
                continue;
            }
            newest = Math.max(newest, event.timestampMillis());
            switch (event.type())
            {
                case CRAFT_ITEM -> crafted.add(event.subject());
                case USE_BLOCK -> used.add(event.subject());
                case KILL_ENTITY -> killed.add(event.subject());
                case CHANGE_DIMENSION -> visited.add(event.subject());
                default ->
                {
                }
            }
        }
        lastEventMillis = newest;
    }

    static Map<String, Integer> inventory(Inventory inventory)
    {
        Map<String, Integer> out = new HashMap<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++)
        {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty())
            {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
                if (id != null)
                {
                    out.merge(id.toString(), stack.getCount(), Integer::sum);
                }
            }
        }
        return out;
    }
}
