package com.mctutor.client.book;

/**
 * Motion that coasts and slows down: a velocity in pixels per millisecond that halves every
 * {@code halfLifeMillis}. {@link #step} returns the distance covered in a frame, integrated
 * exactly, so the total does not depend on the frame rate; the motion stops once slower than
 * {@link #MIN_SPEED}.
 */
public final class Inertia
{
    /** Pixels per millisecond below which the motion stops. */
    public static final double MIN_SPEED = 0.005;

    private final double halfLifeMillis;
    private double velocity;

    public Inertia(double halfLifeMillis)
    {
        this.halfLifeMillis = Math.max(1, halfLifeMillis);
    }

    /** How far a coast starting at {@code velocity} goes in total (ignoring the stop at {@link #MIN_SPEED}). */
    public double reach(double velocityPerMilli)
    {
        return velocityPerMilli * halfLifeMillis / Math.log(2);
    }

    /** Adds speed so the coast goes {@code distance} further, e.g. one notch of the mouse wheel. */
    public void push(double distance)
    {
        velocity += distance * Math.log(2) / halfLifeMillis;
    }

    /** Sets the velocity, e.g. the speed of a drag when the mouse is released. */
    public void fling(double velocityPerMilli)
    {
        velocity = velocityPerMilli;
    }

    public void stop()
    {
        velocity = 0;
    }

    public boolean moving()
    {
        return velocity != 0;
    }

    public double velocity()
    {
        return velocity;
    }

    /** The distance covered in the next {@code dtMillis}; the velocity decays meanwhile. */
    public double step(double dtMillis)
    {
        if (velocity == 0 || dtMillis <= 0)
        {
            return 0;
        }
        double keep = Math.pow(0.5, dtMillis / halfLifeMillis);
        double moved = reach(velocity) * (1 - keep);
        velocity *= keep;
        if (Math.abs(velocity) < MIN_SPEED)
        {
            velocity = 0;
        }
        return moved;
    }
}
