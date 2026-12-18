package com.mctutor.client.book;

/**
 * Double-click detection: a second click within {@link #GAP_MILLIS} and {@link #SLOP} pixels of
 * the first. A double-click is not the start of another one.
 */
public final class Clicks
{
    public static final long GAP_MILLIS = 300;
    public static final double SLOP = 4;

    private long last = Long.MIN_VALUE;
    private double lastX;
    private double lastY;

    /** Records a click; {@code true} when it completes a double-click. */
    public boolean click(double x, double y, long nowMillis)
    {
        boolean twice = last != Long.MIN_VALUE && nowMillis - last <= GAP_MILLIS
                && Math.abs(x - lastX) <= SLOP && Math.abs(y - lastY) <= SLOP;
        last = twice ? Long.MIN_VALUE : nowMillis;
        lastX = x;
        lastY = y;
        return twice;
    }

    /**
     * Whether a span from {@code top} to {@code bottom} shows in a view from {@code viewTop} to
     * {@code viewBottom} widened by {@code margin}; the book skips drawing what does not (culling).
     */
    public static boolean visible(double top, double bottom, double viewTop, double viewBottom, double margin)
    {
        return Math.max(top, bottom) >= viewTop - margin && Math.min(top, bottom) <= viewBottom + margin;
    }
}
