package com.mctutor.client.screen;

import com.mctutor.client.book.Clicks;
import com.mctutor.client.book.Glow;
import com.mctutor.client.book.Inertia;
import com.mctutor.client.book.Motion;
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
 * the links between mods; a ring shows the share of the chapter done. Drag to pan (a quick drag
 * coasts on after the release), scroll to zoom around the cursor, double-click to centre a point;
 * pan and zoom ease to where they are going. Nodes and links outside the view are not drawn.
 */
final class PackMapView
{
    private static final int MAP_DX = 90;
    private static final int MAP_DY = 64;
    private static final int NODE = 12;
    /** Half-life of the eased pan and zoom. */
    private static final double EASE_HALF_LIFE = 45;
    /** Half-life of the coast after a drag. */
    private static final double COAST_HALF_LIFE = 120;
    /** A release later than this after the last drag movement does not coast. */
    private static final long FLING_WINDOW = 60;

    /** The pan and zoom shown, and where they are heading. */
    private double panX;
    private double panY;
    private double zoom = 1.0;
    private double toPanX;
    private double toPanY;
    private double toZoom = 1.0;
    private final Inertia coastX = new Inertia(COAST_HALF_LIFE);
    private final Inertia coastY = new Inertia(COAST_HALF_LIFE);
    private final Glow glow = new Glow(40, 0);
    private boolean dragging;
    private double dragVX;
    private double dragVY;
    private long lastDrag;
    private long lastFrame = -1;

    void reset()
    {
        panX = toPanX = 0;
        panY = toPanY = 0;
        zoom = toZoom = 1.0;
        coastX.stop();
        coastY.stop();
        dragging = false;
    }

    private static double centreX(int x0, int x1)
    {
        return (x0 + x1) / 2.0;
    }

    private static double centreY(int y0)
    {
        return y0 + 34;
    }

    /** Moves the shown pan and zoom toward their targets, and the targets along a coast. */
    private double advance(long now)
    {
        double dt = lastFrame < 0 ? 0 : Math.min(100, now - lastFrame);
        lastFrame = now;
        if (!dragging)
        {
            toPanX += coastX.step(dt);
            toPanY += coastY.step(dt);
        }
        panX = dragging ? toPanX : Motion.approach(panX, toPanX, dt, EASE_HALF_LIFE);
        panY = dragging ? toPanY : Motion.approach(panY, toPanY, dt, EASE_HALF_LIFE);
        zoom = Motion.approach(zoom, toZoom, dt, EASE_HALF_LIFE);
        return dt;
    }

    void render(GuiGraphics g, Font font, QuestGraph graph, QuestProgress progress, Function<Quest, QuestStatus> status,
                Predicate<Chapter> visible, Hits hits, Consumer<String> open, long now, int x0, int y0, int x1, int y1)
    {
        double dt = advance(now);
        g.enableScissor(x0, y0, x1, y1);
        hits.pushClip(x0, y0, x1, y1);
        double ox = centreX(x0, x1) + panX;
        double oy = centreY(y0) + panY;
        Map<String, int[]> centers = new HashMap<>();
        for (Chapter c : MainPath.modChapters(graph.chapters()))
        {
            centers.put(c.modId(), new int[]{c.position().x() * MAP_DX, c.position().y() * MAP_DY});
        }
        // What lies this far outside the view (in screen pixels) may still show part of a node or title.
        double margin = (NODE + MAP_DX / 2.0) * zoom;
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0);
        g.pose().scale((float) zoom, (float) zoom, 1);
        for (ModEdge e : graph.modEdges())
        {
            int[] a = centers.get(e.from());
            int[] b = centers.get(e.to());
            if (a != null && b != null && Clicks.visible(ox + a[0] * zoom, ox + b[0] * zoom, x0, x1, margin)
                    && Clicks.visible(oy + a[1] * zoom, oy + b[1] * zoom, y0, y1, margin))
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
        List<Runnable> regions = new ArrayList<>();
        for (Chapter c : MainPath.modChapters(graph.chapters()))
        {
            int[] p = centers.get(c.modId());
            double sx = ox + p[0] * zoom;
            double sy = oy + p[1] * zoom;
            if (!Clicks.visible(sx, sx, x0, x1, margin) || !Clicks.visible(sy, sy, y0, y1, margin))
            {
                continue;
            }
            int half = (int) Math.ceil((NODE + 1) * zoom);
            int hx = (int) Math.round(sx);
            int hy = (int) Math.round(sy);
            String key = "m:" + c.modId();
            double lift = Motion.outCubic(glow.toward(key, hits.hover(hx - half, hy - half, hx + half, hy + half), dt));
            double fraction = progress.fractionDone(c);
            boolean anyAvailable = c.quests().stream().anyMatch(q -> status.apply(q) == QuestStatus.AVAILABLE);
            int color = fraction >= 1 ? BookDraw.DONE : anyAvailable ? BookDraw.AVAILABLE : BookDraw.LOCKED;
            boolean shown = visible.test(c);
            g.pose().pushPose();
            BookDraw.scaleAround(g, p[0], p[1], 1 + 0.15 * lift);
            BookDraw.node(g, NodeShape.SQUARE, p[0], p[1], NODE, color, BookDraw.stack(c.icon()), !shown);
            BookDraw.ring(g, p[0], p[1], NODE + 4, fraction);
            g.pose().popPose();
            // The title sits on its own background, so no link line runs through it.
            String title = font.plainSubstrByWidth(c.title(), MAP_DX - 6);
            int tw = font.width(title);
            int ty = p[1] + NODE + 7;
            g.fill(p[0] - tw / 2 - 2, ty - 1, p[0] + tw / 2 + 2, ty + 9, 0xE0201D1A);
            g.drawCenteredString(font, title, p[0], ty, shown ? 0xFFFFFF : 0x707070);
            regions.add(() -> hits.add(key, hx - half, hy - half, hx + half, hy + half, () -> open.accept(c.modId()),
                    () -> tooltip(graph, progress, c)));
        }
        g.pose().popPose();
        regions.forEach(Runnable::run);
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

    void startDrag(long now)
    {
        dragging = true;
        coastX.stop();
        coastY.stop();
        toPanX = panX;
        toPanY = panY;
        dragVX = 0;
        dragVY = 0;
        lastDrag = now;
    }

    /** Ends a drag; a drag still moving at the release coasts on. */
    void stopDrag(long now)
    {
        if (dragging && now - lastDrag <= FLING_WINDOW)
        {
            coastX.fling(dragVX);
            coastY.fling(dragVY);
        }
        dragging = false;
    }

    boolean drag(double dx, double dy, long now)
    {
        if (!dragging)
        {
            return false;
        }
        toPanX += dx;
        toPanY += dy;
        double dt = Math.max(1, now - lastDrag);
        // Smoothed speed of the last movements, in pixels per millisecond.
        dragVX = 0.5 * dragVX + 0.5 * dx / dt;
        dragVY = 0.5 * dragVY + 0.5 * dy / dt;
        lastDrag = now;
        return true;
    }

    /** Zooms around the cursor. */
    void zoom(int x0, int y0, int x1, double mouseX, double mouseY, double delta)
    {
        double old = toZoom;
        toZoom = Mth.clamp(toZoom * (delta > 0 ? 1.15 : 1 / 1.15), 0.4, 2.5);
        double cx = mouseX - centreX(x0, x1);
        double cy = mouseY - centreY(y0);
        toPanX = cx - (cx - toPanX) * toZoom / old;
        toPanY = cy - (cy - toPanY) * toZoom / old;
    }

    /** Eases the view so the point under the cursor comes to the middle of the page. */
    void centre(int x0, int y0, int x1, int y1, double mouseX, double mouseY)
    {
        coastX.stop();
        coastY.stop();
        toPanX += centreX(x0, x1) - mouseX;
        toPanY += (y0 + y1) / 2.0 - mouseY;
    }
}
