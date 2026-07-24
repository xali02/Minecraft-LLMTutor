package com.mctutor.client.context;

/**
 * One installed mod (id and version).
 * Maps to an element of {@code context.mods[]} in {@code docs/contract.md}.
 */
public record ModEntry(String id, String version)
{
}
