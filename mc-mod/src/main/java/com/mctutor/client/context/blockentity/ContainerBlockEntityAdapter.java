package com.mctutor.client.context.blockentity;

import com.mctutor.client.context.InventoryEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Adapter for any {@link Container} block entity (chests, barrels, hoppers, etc.).
 * Registered after the furnace adapter so furnaces are not treated as plain containers.
 *
 * <p>A live client read of a container is almost always empty, so the adapter falls back to
 * {@link ContainerObservationCache}: what the player saw while the GUI was open, stamped with
 * its age.
 */
public final class ContainerBlockEntityAdapter implements BlockEntityAdapter
{
    /** Shared cap on how many stacks any single container contributes to the prompt. */
    public static final int MAX_CONTENTS = 12;

    /** A live read reflects this instant, so it is an observation of age zero. */
    private static final long LIVE_READ_AGE_MILLIS = 0L;

    private final ContainerObservationCache observations;

    public ContainerBlockEntityAdapter(ContainerObservationCache observations)
    {
        this.observations = Objects.requireNonNull(observations, "observations");
    }

    @Override
    public boolean supports(BlockEntity blockEntity)
    {
        return blockEntity instanceof Container;
    }

    @Override
    public BlockEntitySnapshot toSnapshot(BlockEntity blockEntity)
    {
        Container container = (Container) blockEntity;
        List<InventoryEntry> contents = extractContents(container);
        String type = BlockEntityIds.typeId(blockEntity);
        BlockPos pos = blockEntity.getBlockPos();

        if (!contents.isEmpty())
        {
            String summary = buildSummary(type, contents.size(), countNonEmptyStacks(container));
            return BlockEntitySnapshot.observed(
                    type, pos.getX(), pos.getY(), pos.getZ(), summary, LIVE_READ_AGE_MILLIS, contents);
        }

        long now = System.currentTimeMillis();
        ContainerObservationCache.Observation seen = observations.find(blockEntity, now);
        if (seen != null)
        {
            String summary = buildSummary(type, seen.contents().size(), seen.totalStacks());
            return BlockEntitySnapshot.observed(
                    type, pos.getX(), pos.getY(), pos.getZ(), summary,
                    seen.ageMillis(now), seen.contents());
        }

        String summary = type + " (" + container.getContainerSize() + " slots)";
        return BlockEntitySnapshot.unknown(type, pos.getX(), pos.getY(), pos.getZ(), summary);
    }

    static List<InventoryEntry> extractContents(Container container)
    {
        List<InventoryEntry> entries = new ArrayList<>();
        for (int slot = 0; slot < container.getContainerSize() && entries.size() < MAX_CONTENTS; slot++)
        {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty())
            {
                continue;
            }
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (itemId == null)
            {
                continue;
            }
            entries.add(new InventoryEntry(itemId.toString(), stack.getCount()));
        }
        return entries;
    }

    /** Counts every non-empty slot, including those beyond the {@link #MAX_CONTENTS} cap. */
    static int countNonEmptyStacks(Container container)
    {
        int count = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++)
        {
            if (!container.getItem(slot).isEmpty())
            {
                count++;
            }
        }
        return count;
    }

    /**
     * Describes the container only. Observability is carried by
     * {@link ContentsState}, so the summary must not restate it.
     */
    private static String buildSummary(String type, int shownStacks, int totalStacks)
    {
        String summary = type + " containing " + totalStacks + " stack(s), showing " + shownStacks;
        int omitted = totalStacks - shownStacks;
        if (omitted > 0)
        {
            summary = summary + " (" + omitted + " omitted)";
        }
        return summary;
    }
}
