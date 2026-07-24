package com.mctutor.client.context;

/**
 * One non-empty stack in the player's inventory.
 * Maps to an element of {@code context.inventory[]} in {@code docs/contract.md}.
 */
public record InventoryEntry(String item, int count)
{
}
