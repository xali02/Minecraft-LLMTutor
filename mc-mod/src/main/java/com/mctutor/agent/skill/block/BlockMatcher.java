package com.mctutor.agent.skill.block;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Which blocks count as "the block the player asked for". An ore also matches its deepslate
 * variant (and vice versa), since players say "iron ore" for both.
 */
public record BlockMatcher(Set<Block> blocks, String label) implements Predicate<BlockState>
{
    public static BlockMatcher of(Block block)
    {
        Set<Block> set = new HashSet<>();
        set.add(block);
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        if (id != null && id.getPath().endsWith("_ore"))
        {
            String path = id.getPath();
            String other = path.startsWith("deepslate_") ? path.substring("deepslate_".length()) : "deepslate_" + path;
            Optional.ofNullable(ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id.getNamespace(), other)))
                    .filter(found -> found != net.minecraft.world.level.block.Blocks.AIR)
                    .ifPresent(set::add);
        }
        return new BlockMatcher(Set.copyOf(set), id == null ? block.toString() : id.toString());
    }

    /** Parses an id like {@code minecraft:iron_ore} or {@code iron_ore}. */
    public static Optional<BlockMatcher> parse(String id)
    {
        ResourceLocation key = ResourceLocation.tryParse(id.contains(":") ? id : "minecraft:" + id);
        if (key == null || !ForgeRegistries.BLOCKS.containsKey(key))
        {
            return Optional.empty();
        }
        return Optional.of(of(ForgeRegistries.BLOCKS.getValue(key)));
    }

    @Override
    public boolean test(BlockState state)
    {
        return blocks.contains(state.getBlock());
    }
}
