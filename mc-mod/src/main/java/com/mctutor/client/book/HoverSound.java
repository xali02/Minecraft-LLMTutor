package com.mctutor.client.book;

import java.util.Objects;

/**
 * When the book plays its hover sound: once as the mouse comes onto a node (any region with a key),
 * never again while it stays on the same node, and not more often than every {@code gapMillis}
 * when the mouse sweeps across many nodes. A node reached within the gap sounds when the gap is
 * over, if the mouse is still on it.
 */
public final class HoverSound
{
    public static final long GAP_MILLIS = 80;

    private final long gapMillis;
    private String current;
    private boolean pending;
    private long last = Long.MIN_VALUE;

    public HoverSound()
    {
        this(GAP_MILLIS);
    }

    public HoverSound(long gapMillis)
    {
        this.gapMillis = gapMillis;
    }

    /**
     * Tells which node is under the mouse this frame ({@code null} for none); {@code true} when the
     * hover sound plays now.
     */
    public boolean hover(String key, long nowMillis)
    {
        if (!Objects.equals(key, current))
        {
            current = key;
            pending = key != null;
        }
        if (!pending || (last != Long.MIN_VALUE && nowMillis - last < gapMillis))
        {
            return false;
        }
        pending = false;
        last = nowMillis;
        return true;
    }
}
