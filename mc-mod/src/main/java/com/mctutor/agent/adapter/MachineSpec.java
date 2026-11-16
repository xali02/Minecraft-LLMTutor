package com.mctutor.agent.adapter;

import net.minecraft.resources.ResourceLocation;

import java.util.Set;

/**
 * A processing block the companion can operate: which blocks, which recipe type they run, and
 * which container slots take the input, the fuel ({@code -1} for none) and give the output.
 */
public record MachineSpec(String kind, ResourceLocation recipeType, Set<ResourceLocation> blocks, int inputSlot, int fuelSlot,
                          int outputSlot, String mod)
{
}
