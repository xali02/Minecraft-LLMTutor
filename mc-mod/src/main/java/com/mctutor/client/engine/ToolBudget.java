package com.mctutor.client.engine;

import java.time.Duration;

/**
 * What one question is allowed to spend on letting the model look things up.
 *
 * <p>Three separate limits because they guard different failure modes: {@code wallClock} keeps
 * the player from staring at chat, {@code maxRounds} stops a model that keeps asking for one
 * more thing, and {@code maxCallsPerRound} stops a single turn from flooding the prompt.
 *
 * @param wallClock        checked only before starting a round, so a request already in flight
 *                         runs to completion and the real total can exceed this
 * @param maxRounds        rounds in which tools may be used; one further request is always made
 *                         afterwards, without tools, to get the actual answer
 * @param maxCallsPerRound lookups actually executed per round; the rest are refused with an
 *                         explanation the model can act on
 */
public record ToolBudget(Duration wallClock, int maxRounds, int maxCallsPerRound)
{
    public static final ToolBudget DEFAULT = new ToolBudget(Duration.ofSeconds(30), 3, 4);

    public ToolBudget
    {
        if (wallClock == null || wallClock.isNegative() || wallClock.isZero())
        {
            throw new IllegalArgumentException("wallClock must be positive");
        }
        if (maxRounds < 0)
        {
            throw new IllegalArgumentException("maxRounds must not be negative");
        }
        if (maxCallsPerRound < 1)
        {
            throw new IllegalArgumentException("maxCallsPerRound must be at least 1");
        }
    }
}
