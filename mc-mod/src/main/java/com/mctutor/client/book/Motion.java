package com.mctutor.client.book;

/**
 * Easing curves and smoothing for the quest book's motion. Every curve maps progress {@code 0..1}
 * (clamped) to {@code 0..1}, starting at 0 and ending at 1.
 */
public final class Motion
{
    /** Overshoot of {@link #outBack}. */
    private static final double BACK = 1.70158;
    /** {@link #approach} snaps to the target once closer than this. */
    private static final double SNAP = 1e-3;

    private Motion()
    {
    }

    public static double clamp01(double t)
    {
        return t <= 0 ? 0 : t >= 1 ? 1 : t;
    }

    /** Fast start, gentle stop. */
    public static double outCubic(double t)
    {
        double u = 1 - clamp01(t);
        return 1 - u * u * u;
    }

    /** Gentle start and stop. */
    public static double inOutCubic(double t)
    {
        t = clamp01(t);
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    }

    /** Runs a little past 1 before settling on it (a pop). */
    public static double outBack(double t)
    {
        double u = clamp01(t) - 1;
        return 1 + (BACK + 1) * u * u * u + BACK * u * u;
    }

    /**
     * {@code current} moved toward {@code target} for {@code dtMillis}, closing half the gap every
     * {@code halfLifeMillis} (exponential smoothing that does not depend on the frame rate); the
     * target itself once the gap is tiny, or when the half-life is not positive.
     */
    public static double approach(double current, double target, double dtMillis, double halfLifeMillis)
    {
        if (halfLifeMillis <= 0 || dtMillis < 0)
        {
            return halfLifeMillis <= 0 ? target : current;
        }
        double next = target + (current - target) * Math.pow(0.5, dtMillis / halfLifeMillis);
        return Math.abs(next - target) < SNAP ? target : next;
    }

    /** A smooth wave from 0 up to 1 and back to 0 once every {@code periodMillis}, at 0 on each whole period. */
    public static double pulse(long nowMillis, long periodMillis)
    {
        if (periodMillis <= 0)
        {
            return 0;
        }
        double phase = Math.floorMod(nowMillis, periodMillis) / (double) periodMillis;
        return 0.5 - 0.5 * Math.cos(2 * Math.PI * phase);
    }

    public static double lerp(double from, double to, double t)
    {
        return from + (to - from) * t;
    }
}
