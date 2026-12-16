package com.mctutor.client.screen;

import com.mctutor.client.book.NodeShape;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestKind;
import com.mctutor.quest.QuestRole;
import com.mctutor.quest.QuestStatus;
import com.mctutor.quest.QuestTarget;
import com.mojang.math.Axis;
import net.minecraft.advancements.Advancement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Drawing helpers and display names shared by the quest book, the pack map and the HUD line. */
final class BookDraw
{
    static final int DONE = 0xFF3FA34D;
    static final int AVAILABLE = 0xFFE0B030;
    static final int LOCKED = 0xFF5C5C5C;
    /** Frame of a badge or entry pointing to another mod's quest. */
    static final int LINK = 0xFF6090E0;
    /** Frame of a badge pointing to a prerequisite in another lesson. */
    static final int ELSEWHERE = 0xFFB49CD8;
    static final int INNER = 0xFF1C1B19;
    static final int LINE = 0xFF6E6A64;
    static final int LINE_DONE = 0xFF3F8A4A;
    private static final int DIM = 0xB0141414;

    /** Filled rectangles {y0, y1, x0, x1} per shape and radius, merged from the shape's pixel runs. */
    private static final Map<Integer, List<int[]>> RECTS = new HashMap<>();

    private BookDraw()
    {
    }

    static int statusColor(QuestStatus status)
    {
        return switch (status)
        {
            case DONE -> DONE;
            case AVAILABLE -> AVAILABLE;
            case LOCKED -> LOCKED;
        };
    }

    static String statusText(QuestStatus status)
    {
        return switch (status)
        {
            case DONE -> "Done";
            case AVAILABLE -> "Available";
            case LOCKED -> "Locked";
        };
    }

    static String roleText(QuestRole role)
    {
        return switch (role)
        {
            case CORE -> "Core quest";
            case SIDE -> "Side quest";
            case REFERENCE -> "Reference";
        };
    }

    private static List<int[]> rects(NodeShape shape, int radius)
    {
        return RECTS.computeIfAbsent(shape.ordinal() * 1000 + radius, k ->
        {
            List<int[]> out = new ArrayList<>();
            for (int[] span : shape.spans(radius))
            {
                int[] merged = null;
                for (int[] rect : out)
                {
                    if (rect[1] == span[0] && rect[2] == span[1] && rect[3] == span[2])
                    {
                        merged = rect;
                    }
                }
                if (merged != null)
                {
                    merged[1]++;
                }
                else
                {
                    out.add(new int[]{span[0], span[0] + 1, span[1], span[2]});
                }
            }
            return out;
        });
    }

    static void shape(GuiGraphics g, NodeShape shape, int cx, int cy, int radius, int color)
    {
        for (int[] r : rects(shape, radius))
        {
            g.fill(cx + r[2], cy + r[0], cx + r[3], cy + r[1], color);
        }
    }

    /** A quest node: the shape in its status colour around the item icon; faded when filtered out. */
    static void node(GuiGraphics g, NodeShape shape, int cx, int cy, int radius, int frame, ItemStack icon, boolean dimmed)
    {
        shape(g, shape, cx, cy, radius + 1, 0xFF000000);
        shape(g, shape, cx, cy, radius, frame);
        shape(g, shape, cx, cy, radius - (shape == NodeShape.STAR ? 3 : 2), INNER);
        g.renderItem(icon, cx - 8, cy - 8);
        if (dimmed)
        {
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            shape(g, shape, cx, cy, radius + 1, DIM);
            g.pose().popPose();
        }
    }

    /** A node twice the size with the icon drawn at twice its size (the quest card). */
    static void bigNode(GuiGraphics g, NodeShape shape, int cx, int cy, int radius, int frame, ItemStack icon)
    {
        shape(g, shape, cx, cy, radius + 1, 0xFF000000);
        shape(g, shape, cx, cy, radius, frame);
        shape(g, shape, cx, cy, radius - (shape == NodeShape.STAR ? 4 : 3), INNER);
        item(g, icon, cx - 16, cy - 16, 2f);
    }

    /** An item icon at {@code scale} (0.5 for an 8 pixel badge, 2 for a 32 pixel icon). */
    static void item(GuiGraphics g, ItemStack stack, int x, int y, float scale)
    {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
    }

    /** A small framed icon: 10 pixels with an 8 pixel item. */
    static void badge(GuiGraphics g, int x, int y, int frame, ItemStack icon)
    {
        g.fill(x, y, x + 10, y + 10, frame);
        g.fill(x + 1, y + 1, x + 9, y + 9, INNER);
        item(g, icon, x + 1, y + 1, 0.5f);
    }

    static void bar(GuiGraphics g, int x, int y, int w, int h, double fraction, int color)
    {
        g.fill(x, y, x + w, y + h, 0xFF35312C);
        int filled = (int) Math.round(w * Math.max(0, Math.min(1, fraction)));
        if (filled > 0)
        {
            g.fill(x, y, x + filled, y + h, color);
        }
    }

    /** A check box, ticked or not. */
    static void tick(GuiGraphics g, int x, int y, boolean done)
    {
        g.fill(x, y, x + 9, y + 9, 0xFF000000);
        g.fill(x + 1, y + 1, x + 8, y + 8, done ? DONE : 0xFF3A3632);
        if (done)
        {
            int[][] mark = {{2, 4}, {3, 5}, {4, 6}, {5, 5}, {6, 4}, {7, 3}, {7, 2}};
            for (int[] p : mark)
            {
                g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, 0xFFFFFFFF);
            }
        }
    }

    static void scrollbar(GuiGraphics g, int x, int top, int bottom, int content, int scroll)
    {
        int visible = bottom - top;
        if (content <= visible || visible <= 0)
        {
            return;
        }
        int barHeight = Math.max(12, visible * visible / content);
        int barY = top + (visible - barHeight) * scroll / Math.max(1, content - visible);
        g.fill(x, barY, x + 2, barY + barHeight, 0xFF8A7E6E);
    }

    /** A straight line of {@code thickness} pixels. */
    static void line(GuiGraphics g, int x1, int y1, int x2, int y2, int thickness, int color)
    {
        double dx = x2 - x1;
        double dy = y2 - y1;
        int length = (int) Math.round(Math.sqrt(dx * dx + dy * dy));
        g.pose().pushPose();
        g.pose().translate(x1, y1, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        int half = Math.max(1, thickness / 2);
        g.fill(0, -half, length, thickness - half, color);
        g.pose().popPose();
    }

    /** A progress ring: the done fraction in green, clockwise from the top. */
    static void ring(GuiGraphics g, int cx, int cy, int radius, double fraction)
    {
        int segments = 32;
        for (int i = 0; i < segments; i++)
        {
            double angle = -Math.PI / 2 + 2 * Math.PI * i / segments;
            int x = cx + (int) Math.round(radius * Math.cos(angle));
            int y = cy + (int) Math.round(radius * Math.sin(angle));
            g.fill(x - 1, y - 1, x + 1, y + 1, i < fraction * segments ? DONE : 0xFF303030);
        }
    }

    /** The item for {@code itemId}, or a book when there is none. */
    static ItemStack stack(String itemId)
    {
        return item(itemId).orElseGet(() -> new ItemStack(Items.BOOK));
    }

    static Optional<ItemStack> item(String itemId)
    {
        ResourceLocation id = ResourceLocation.tryParse(itemId == null ? "" : itemId);
        if (id == null || !ForgeRegistries.ITEMS.containsKey(id))
        {
            return Optional.empty();
        }
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item == null || item == Items.AIR ? Optional.empty() : Optional.of(new ItemStack(item));
    }

    /** What the game calls {@code id}: an item, block, creature or advancement title, else the id's last part in words. */
    static String name(String id)
    {
        ResourceLocation rl = ResourceLocation.tryParse(id == null ? "" : id);
        if (rl == null || id.isBlank())
        {
            return id == null ? "" : id;
        }
        Optional<ItemStack> item = item(id);
        if (item.isPresent())
        {
            return item.get().getHoverName().getString();
        }
        if (ForgeRegistries.BLOCKS.containsKey(rl))
        {
            return ForgeRegistries.BLOCKS.getValue(rl).getName().getString();
        }
        if (ForgeRegistries.ENTITY_TYPES.containsKey(rl))
        {
            return ForgeRegistries.ENTITY_TYPES.getValue(rl).getDescription().getString();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null)
        {
            Advancement advancement = mc.getConnection().getAdvancements().getAdvancements().get(rl);
            if (advancement != null && advancement.getDisplay() != null)
            {
                return advancement.getDisplay().getTitle().getString();
            }
        }
        String path = rl.getPath().substring(rl.getPath().lastIndexOf('/') + 1).replace('_', ' ');
        return path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    /** What a quest or checklist task asks, in the game's names. */
    static String goal(QuestKind kind, QuestTarget target, int tasks)
    {
        String t = name(target.id());
        return switch (kind)
        {
            case OBTAIN_ITEM -> "Have " + (target.count() > 1 ? target.count() + " " : "") + t;
            case CRAFT_ITEM -> "Craft " + t;
            case VISIT_DIMENSION -> "Enter " + t;
            case ADVANCEMENT -> "Earn the advancement " + t;
            case USE_BLOCK -> "Use " + t;
            case KILL_ENTITY -> "Defeat " + t;
            case READ -> "Read this page";
            case PLACE_BLOCK -> "Place " + t;
            case BUILD -> "Build around " + t;
            case INTERACT -> target.with().isEmpty() ? "Open " + t : "Use " + name(target.with()) + " on " + t;
            case CHECKLIST -> "Finish " + tasks + (tasks == 1 ? " task" : " tasks");
            case COMPLETE_QUEST -> "Complete " + com.mctutor.client.quest.QuestClient.graph().flatMap(g -> g.quest(target.id()))
                    .map(Quest::title).orElse(target.id());
        };
    }

    static String goal(Quest q)
    {
        return goal(q.kind(), q.target(), q.tasks().size());
    }

    /** What a quest asks, in ids, for the tutor's question. */
    static String goalIds(Quest q)
    {
        String target = q.target().id();
        return switch (q.kind())
        {
            case OBTAIN_ITEM -> "have " + q.target().count() + "x " + target;
            case CRAFT_ITEM -> "craft " + target;
            case VISIT_DIMENSION -> "enter " + target;
            case ADVANCEMENT -> "advancement " + target;
            case USE_BLOCK -> "use " + target;
            case KILL_ENTITY -> "defeat " + target;
            case READ -> "read";
            case PLACE_BLOCK -> "place " + target;
            case BUILD -> "build around " + target;
            case INTERACT -> q.target().with().isEmpty() ? "open " + target : "use " + q.target().with() + " on " + target;
            case CHECKLIST -> q.tasks().size() + " tasks";
            case COMPLETE_QUEST -> "complete quest " + target;
        };
    }

    /** Scales what is drawn next by {@code scale} around {@code cx, cy} (call between pushPose and popPose). */
    static void scaleAround(GuiGraphics g, double cx, double cy, double scale)
    {
        g.pose().translate(cx, cy, 0);
        g.pose().scale((float) scale, (float) scale, 1);
        g.pose().translate(-cx, -cy, 0);
    }

    /** {@code rgb} with the alpha of {@code opacity} (0..1). */
    static int alpha(int rgb, double opacity)
    {
        int a = (int) Math.round(255 * Math.max(0, Math.min(1, opacity)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    static String lower(String text)
    {
        return text.toLowerCase(Locale.ROOT);
    }
}
