package com.mctutor.agent.adapter;

import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

import java.util.Optional;

/**
 * Slot access to a machine's block entity: through {@link Container} when it implements it (vanilla
 * and most mods), otherwise through Forge's item handler capability.
 */
public interface MachineAccess
{
    ItemStack get(int slot);

    /** Inserts into one slot; returns what did not fit. */
    ItemStack insert(int slot, ItemStack stack);

    ItemStack extract(int slot, int count);

    static Optional<MachineAccess> of(BlockEntity entity)
    {
        if (entity instanceof Container container)
        {
            return Optional.of(new MachineAccess()
            {
                @Override public ItemStack get(int slot) { return container.getItem(slot); }

                @Override
                public ItemStack insert(int slot, ItemStack stack)
                {
                    ItemStack present = container.getItem(slot);
                    if (present.isEmpty())
                    {
                        if (!container.canPlaceItem(slot, stack))
                        {
                            return stack;
                        }
                        ItemStack rest = stack.copy();
                        container.setItem(slot, rest.split(Math.min(rest.getCount(), Math.min(rest.getMaxStackSize(), container.getMaxStackSize()))));
                        container.setChanged();
                        return rest;
                    }
                    if (!ItemStack.isSameItemSameTags(present, stack))
                    {
                        return stack;
                    }
                    ItemStack rest = stack.copy();
                    int move = Math.min(rest.getCount(), present.getMaxStackSize() - present.getCount());
                    present.grow(move);
                    rest.shrink(move);
                    container.setChanged();
                    return rest;
                }

                @Override
                public ItemStack extract(int slot, int count)
                {
                    ItemStack taken = container.removeItem(slot, count);
                    container.setChanged();
                    return taken;
                }
            });
        }
        Optional<IItemHandler> handler = entity.getCapability(ForgeCapabilities.ITEM_HANDLER, null).resolve();
        return handler.map(h -> new MachineAccess()
        {
            @Override public ItemStack get(int slot) { return h.getStackInSlot(slot); }
            @Override public ItemStack insert(int slot, ItemStack stack) { return h.insertItem(slot, stack, false); }
            @Override public ItemStack extract(int slot, int count) { return h.extractItem(slot, count, false); }
        });
    }
}
