package com.mctutor.client.book;

import java.util.function.DoubleUnaryOperator;

/** A one-shot animation: its progress from 0 at {@code start} to 1 after {@code duration} milliseconds. */
public record Anim(long start, long duration)
{
    /** An animation that is already over. */
    public static final Anim DONE = new Anim(0, 0);

    public static Anim from(long nowMillis, long durationMillis)
    {
        return new Anim(nowMillis, durationMillis);
    }

    /** Linear progress at {@code now}: 0 before the start, 1 from the end on. */
    public double progress(long nowMillis)
    {
        return duration <= 0 ? 1 : Motion.clamp01((nowMillis - start) / (double) duration);
    }

    public double eased(long nowMillis, DoubleUnaryOperator curve)
    {
        return curve.applyAsDouble(progress(nowMillis));
    }

    public boolean done(long nowMillis)
    {
        return progress(nowMillis) >= 1;
    }
}
