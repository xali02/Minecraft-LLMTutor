package com.mctutor.client.quest;

import com.mctutor.MCTutorMod;
import com.mctutor.client.context.activity.ActivityEvent;
import com.mctutor.client.context.activity.ActivityRecorder;
import com.mctutor.client.context.advancement.AdvancementCollector;
import com.mctutor.quest.BuildPattern;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.ProgressEvaluator;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestKind;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Checks quests once a second on the client: the inventory, earned advancements and the current
 * dimension, plus crafted items, used and placed blocks, items used on blocks, opened block
 * screens and killed creatures from the activity log (and the crafting event directly). Build
 * quests are checked in the world around each block placed since the last check. Finished
 * checklist tasks are saved as they happen. Completed quests go to {@link QuestFeedback} (toasts
 * and sounds); their children unlock through their prerequisites.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ProgressTracker
{
    static final int CHECK_TICKS = 20;
    private static final Set<String> crafted = new HashSet<>();
    private static final Set<String> used = new HashSet<>();
    private static final Set<String> killed = new HashSet<>();
    private static final Set<String> visited = new HashSet<>();
    private static final Set<String> placed = new HashSet<>();
    private static final Set<BlockPos> placedAt = new HashSet<>();
    private static final Set<String> interactions = new HashSet<>();
    private static final Set<String> opened = new HashSet<>();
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
        clearPlacements();
    }

    private static void clearPlacements()
    {
        placed.clear();
        placedAt.clear();
        interactions.clear();
        opened.clear();
    }

    static void check(Minecraft mc, QuestGraph graph)
    {
        readActivity();
        visited.add(mc.level.dimension().location().toString());
        ProgressEvaluator.Observation seen = new ProgressEvaluator.Observation(inventory(mc.player.getInventory()),
                Set.copyOf(AdvancementCollector.collectCompleted(4096)), visited, crafted, used, killed, placed,
                interactions, opened, built(mc.level, graph));
        for (ProgressEvaluator.TaskDone task : ProgressEvaluator.newTasks(graph, QuestClient.progress(), seen))
        {
            QuestClient.completeTask(task.questId(), task.taskId());
        }
        List<Quest> fresh = new ArrayList<>();
        for (Quest quest : ProgressEvaluator.newlyDone(graph, QuestClient.progress(), seen))
        {
            if (QuestClient.complete(quest))
            {
                fresh.add(quest);
            }
        }
        QuestFeedback.completed(fresh);
        // Single-use facts are spent once checked against the current graph.
        crafted.clear();
        used.clear();
        killed.clear();
        clearPlacements();
    }

    /**
     * Ids of the not yet done build quests whose pattern stands in the world with its centre at, or
     * next to, a block placed since the last check.
     */
    static Set<String> built(Level level, QuestGraph graph)
    {
        if (placedAt.isEmpty())
        {
            return Set.of();
        }
        Set<String> out = new HashSet<>();
        for (Chapter chapter : graph.chapters())
        {
            for (Quest quest : chapter.quests())
            {
                if (quest.kind() != QuestKind.BUILD || quest.pattern() == null || QuestClient.progress().isDone(quest.id()))
                {
                    continue;
                }
                search:
                for (BlockPos pos : placedAt)
                {
                    for (BlockPos centre : List.of(pos, pos.above(), pos.below(), pos.north(), pos.south(), pos.east(), pos.west()))
                    {
                        if (quest.pattern().matches(lookup(level, centre)))
                        {
                            out.add(quest.id());
                            break search;
                        }
                    }
                }
            }
        }
        return out;
    }

    private static BuildPattern.Lookup lookup(Level level, BlockPos centre)
    {
        return new BuildPattern.Lookup()
        {
            @Override
            public String block(int dx, int dy, int dz)
            {
                ResourceLocation id = ForgeRegistries.BLOCKS.getKey(level.getBlockState(centre.offset(dx, dy, dz)).getBlock());
                return id == null ? "" : id.toString();
            }

            @Override
            public String property(String name)
            {
                BlockState state = level.getBlockState(centre);
                for (Property<?> property : state.getProperties())
                {
                    if (property.getName().equals(name))
                    {
                        return valueName(state, property);
                    }
                }
                return null;
            }
        };
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property)
    {
        return property.getName(state.getValue(property));
    }

    private static BlockPos position(String detail)
    {
        String[] parts = detail.split(",");
        if (parts.length != 3)
        {
            return null;
        }
        try
        {
            return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }
        catch (NumberFormatException e)
        {
            return null;
        }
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
                case PLACE_BLOCK ->
                {
                    placed.add(event.subject());
                    BlockPos pos = position(event.detail());
                    if (pos != null)
                    {
                        placedAt.add(pos);
                    }
                }
                case INTERACT -> interactions.add(event.detail() + "@" + event.subject());
                case OPEN_CONTAINER -> opened.add(event.subject());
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
