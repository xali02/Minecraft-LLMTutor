package com.mctutor.client.context;

/**
 * Player block position in the current dimension.
 * Maps to {@code context.position} in {@code docs/contract.md}.
 */
public record Position(int x, int y, int z)
{
}
