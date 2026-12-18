package com.mctutor.client.screen;

import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

/**
 * Clickable regions and tooltips recorded while the book draws a frame, cut to the panel being
 * drawn (a scrolled list must not take clicks above or below its window). The last region added
 * at a point wins, as it was drawn on top.
 */
final class Hits
{
    /** A region with what a click does and what its tooltip says; either may be {@code null}. */
    record Hit(String key, int x0, int y0, int x1, int y1, Runnable action, Supplier<List<Component>> tooltip)
    {
        boolean contains(double x, double y)
        {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final Deque<int[]> clips = new ArrayDeque<>();
    private double mouseX = -1;
    private double mouseY = -1;

    /** Starts a frame with the mouse at {@code x, y}. */
    void begin(double x, double y)
    {
        hits.clear();
        clips.clear();
        mouseX = x;
        mouseY = y;
    }

    void pushClip(int x0, int y0, int x1, int y1)
    {
        int[] top = clips.peekLast();
        clips.addLast(top == null ? new int[]{x0, y0, x1, y1}
                : new int[]{Math.max(x0, top[0]), Math.max(y0, top[1]), Math.min(x1, top[2]), Math.min(y1, top[3])});
    }

    void popClip()
    {
        clips.pollLast();
    }

    void add(int x0, int y0, int x1, int y1, Runnable action, Supplier<List<Component>> tooltip)
    {
        add(null, x0, y0, x1, y1, action, tooltip);
    }

    /** A region with a {@code key} naming what it shows (a node), for the hover sound and the hover glow. */
    void add(String key, int x0, int y0, int x1, int y1, Runnable action, Supplier<List<Component>> tooltip)
    {
        int[] clip = clips.peekLast();
        if (clip != null)
        {
            x0 = Math.max(x0, clip[0]);
            y0 = Math.max(y0, clip[1]);
            x1 = Math.min(x1, clip[2]);
            y1 = Math.min(y1, clip[3]);
        }
        if (x1 > x0 && y1 > y0)
        {
            hits.add(new Hit(key, x0, y0, x1, y1, action, tooltip));
        }
    }

    /** {@code true} when the mouse is over the region and inside the current clip. */
    boolean hover(int x0, int y0, int x1, int y1)
    {
        int[] clip = clips.peekLast();
        if (clip != null && (mouseX < clip[0] || mouseX >= clip[2] || mouseY < clip[1] || mouseY >= clip[3]))
        {
            return false;
        }
        return mouseX >= x0 && mouseX < x1 && mouseY >= y0 && mouseY < y1;
    }

    Hit at(double x, double y)
    {
        for (int i = hits.size() - 1; i >= 0; i--)
        {
            if (hits.get(i).contains(x, y))
            {
                return hits.get(i);
            }
        }
        return null;
    }

    /** The key of the region under {@code x, y}, {@code null} for none or one without a key. */
    String keyAt(double x, double y)
    {
        Hit hit = at(x, y);
        return hit == null ? null : hit.key();
    }
}
