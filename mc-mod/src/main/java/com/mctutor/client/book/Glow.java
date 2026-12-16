package com.mctutor.client.book;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-node animation values of the book. {@link #toward} eases a value toward 1 while a node is on
 * (hovered) and back to 0 when it is off; {@link #once} runs a one-shot flash that starts the first
 * time a node asks for it and then stays over.
 */
public final class Glow
{
    private final double halfLifeMillis;
    private final long flashMillis;
    private final Map<String, Double> levels = new HashMap<>();
    private final Map<String, Long> flashes = new HashMap<>();

    public Glow(double halfLifeMillis, long flashMillis)
    {
        this.halfLifeMillis = halfLifeMillis;
        this.flashMillis = flashMillis;
    }

    /** The level of {@code key} after {@code dtMillis} more toward 1 (on) or 0 (off). */
    public double toward(String key, boolean on, double dtMillis)
    {
        double now = levels.getOrDefault(key, 0.0);
        double next = Motion.approach(now, on ? 1 : 0, dtMillis, halfLifeMillis);
        if (next == 0)
        {
            levels.remove(key);
        }
        else
        {
            levels.put(key, next);
        }
        return next;
    }

    /**
     * The strength of {@code key}'s flash at {@code now}, from 1 when it starts (the first call)
     * down to 0 when it is over; 0 for every later call.
     */
    public double once(String key, long nowMillis)
    {
        long start = flashes.computeIfAbsent(key, k -> nowMillis);
        return 1 - Anim.from(start, flashMillis).progress(nowMillis);
    }

    /** {@code true} once {@code key}'s flash has started. */
    public boolean started(String key)
    {
        return flashes.containsKey(key);
    }
}
