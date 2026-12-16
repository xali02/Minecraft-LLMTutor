package com.mctutor.client.screen;

import com.mctutor.client.book.NodeShape;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.MainPath;
import com.mctutor.quest.ModEdge;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestProgress;
import com.mctutor.quest.QuestStatus;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The pack map page of the quest book: one node per mod chapter at its saved map position, with
 * the links between mods; a ring shows the share of the chapter done. Drag to pan, scroll to zoom.
 */
final class PackMapView
{
    private static final int MAP_DX = 90;
    private static final int MAP_DY = 64;
    private static final int NODE = 12;

    private double panX;
    private double panY;
    private double zoom = 1.0;
    private boolean dragging;

    void reset()
    {
        panX = 0;
        panY = 0;
        zoom = 1.0;
    }

    private double originX(int x0, int x1)
    {
        return (x0 + x1) / 2.0 + panX;
    }

    private double originY(int y0)
    {
        return y0 + 34 + panY;
    }

    void render(GuiGraphics g, Font font, QuestGraph graph, QuestProgress progress, Function<Quest, QuestStatus> status,
                Predicate<Chapter> visible, Hits hits, Consumer<String> open, int x0, int y0, int x1, int y1)
    {
        g.enableScissor(x0, y0, x1, y1);
        hits.pushClip(x0, y0, x1, y1);
        double ox = originX(x0, x1);
        double oy = originY(y0);
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0);
        g.pose().scale((float) zoom, (float) zoom, 1);
        Map<String, int[]> centers = new HashMap<>();
        for (Chapter c : MainPath.modChapters(graph.chapters()))
        {
            centers.put(c.modId(), new int[]{c.position().x() * MAP_DX, c.position().y() * MAP_DY});
        }
        for (ModEdge e : graph.modEdges())
        {
            int[] a = centers.get(e.from());
            int[] b = centers.get(e.to());
            if (a != null && b != null)
            {
                int color = switch (e.kind())
                {
                    case ADDON_OF -> 0xFFD8B040;
                    case REQUIRES -> 0xFF6090E0;
                    case SHARES_MATERIALS -> 0xFF808080;
                };
                BookDraw.line(g, a[0], a[1], b[0], b[1], 1 + (int) Math.round(e.weight() * 3), color);
            }
        }
        for (Chapter c : MainPath.modChapters(graph.chapters()))
        {
            int[] p = centers.get(c.modId());
            double fraction = progress.fractionDone(c);
            boolean anyAvailable = c.quests().stream().anyMatch(q -> status.apply(q) == QuestStatus.AVAILABLE);
            int color = fraction >= 1 ? BookDraw.DONE : anyAvailable ? BookDraw.AVAILABLE : BookDraw.LOCKED;
            boolean shown = visible.test(c);
            BookDraw.node(g, NodeShape.SQUARE, p[0], p[1], NODE, color, BookDraw.stack(c.icon()), !shown);
            BookDraw.ring(g, p[0], p[1], NODE + 4, fraction);
            // The title sits on its own background, so no link line runs through it.
            String title = font.plainSubstrByWidth(c.title(), MAP_DX - 6);
            int tw = font.width(title);
            int ty = p[1] + NODE + 7;
            g.fill(p[0] - tw / 2 - 2, ty - 1, p[0] + tw / 2 + 2, ty + 9, 0xE0201D1A);
            g.drawCenteredString(font, title, p[0], ty, shown ? 0xFFFFFF : 0x707070);
        }
        g.pose().popPose();
        for (Chapter c : MainPath.modChapters(graph.chapters()))
        {
            int[] p = centers.get(c.modId());
            int sx = (int) Math.round(ox + p[0] * zoom);
            int sy = (int) Math.round(oy + p[1] * zoom);
            int half = (int) Math.ceil((NODE + 1) * zoom);
            hits.add(sx - half, sy - half, sx + half, sy + half, () -> open.accept(c.modId()), () -> tooltip(graph, progress, c));
        }
        hits.popClip();
        g.disableScissor();
    }

    private static List<Component> tooltip(QuestGraph graph, QuestProgress progress, Chapter c)
    {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(c.title()));
        lines.add(Component.literal(Math.round(100 * progress.fractionDone(c)) + "% of " + c.quests().size() + " quests"));
        for (ModEdge e : graph.modEdges())
        {
            if (e.touches(c.modId()))
            {
                lines.add(Component.literal(e.reason()).withStyle(ChatFormatting.GRAY));
            }
        }
        lines.add(Component.literal("Click to open the chapter").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    void startDrag()
    {
        dragging = true;
    }

    void stopDrag()
    {
        dragging = false;
    }

    boolean drag(double dx, double dy)
    {
        if (!dragging)
        {
            return false;
        }
        panX += dx;
        panY += dy;
        return true;
    }

    /** Zooms around the cursor. */
    void zoom(int x0, int y0, int x1, double mouseX, double mouseY, double delta)
    {
        double old = zoom;
        zoom = Mth.clamp(zoom * (delta > 0 ? 1.15 : 1 / 1.15), 0.4, 2.5);
        double cx = mouseX - (x0 + x1) / 2.0;
        double cy = mouseY - y0 - 34;
        panX = cx - (cx - panX) * zoom / old;
        panY = cy - (cy - panY) * zoom / old;
    }
}
