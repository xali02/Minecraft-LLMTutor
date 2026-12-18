package com.mctutor.client.book;

/**
 * A scrolled offset in pixels for one panel of the book: the mouse wheel pushes it with
 * {@link Inertia} so it coasts to a stop, and {@link #glideTo} eases it to a target (an eased
 * jump, used to centre a quest). {@link #update} advances it to the current time and keeps it
 * within {@code 0..max}; hitting either end stops the coast.
 */
public final class Scroll
{
    /** Half-life of the wheel's coast. */
    public static final double COAST_HALF_LIFE = 70;
    /** How long an eased jump takes. */
    public static final long GLIDE_MILLIS = 260;

    private final Inertia inertia = new Inertia(COAST_HALF_LIFE);
    private double position;
    private Anim glide = Anim.DONE;
    private boolean gliding;
    private double glideFrom;
    private double glideTo;
    private long last = Long.MIN_VALUE;

    /** One wheel movement of {@code distance} pixels (positive scrolls down); stops a glide. */
    public void wheel(double distance)
    {
        gliding = false;
        inertia.push(distance);
    }

    /** Eases from where it is to {@code target} from {@code now} on; stops the coast. */
    public void glideTo(double target, long nowMillis)
    {
        inertia.stop();
        glideFrom = position;
        glideTo = Math.max(0, target);
        glide = Anim.from(nowMillis, GLIDE_MILLIS);
        gliding = true;
    }

    /** Jumps to {@code target} at once, stopping any motion. */
    public void set(double target)
    {
        inertia.stop();
        gliding = false;
        position = Math.max(0, target);
    }

    public boolean moving()
    {
        return inertia.moving() || gliding;
    }

    /** The offset at {@code now}, kept within {@code 0..max}. */
    public int update(long nowMillis, int max)
    {
        long dt = last == Long.MIN_VALUE ? 0 : Math.min(100, Math.max(0, nowMillis - last));
        last = nowMillis;
        if (gliding)
        {
            position = Motion.lerp(glideFrom, glideTo, glide.eased(nowMillis, Motion::outCubic));
            gliding = !glide.done(nowMillis);
        }
        else
        {
            position += inertia.step(dt);
        }
        double limit = Math.max(0, max);
        if (position <= 0 || position >= limit)
        {
            inertia.stop();
            position = Math.max(0, Math.min(limit, position));
        }
        return (int) Math.round(position);
    }

    /** The offset as last updated. */
    public int value()
    {
        return (int) Math.round(position);
    }
}
