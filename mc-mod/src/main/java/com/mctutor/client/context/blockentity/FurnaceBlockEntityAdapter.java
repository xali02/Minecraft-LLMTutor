package com.mctutor.client.context.blockentity;

import com.mctutor.client.context.InventoryEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Adapter for furnace-like block entities (furnace, blast furnace, smoker).
 * Produces a short smelting-oriented summary plus capped slot contents.
 *
 * <p>Vanilla furnaces are no exception to the sync limitation: {@code AbstractFurnaceBlockEntity}
 * does not override {@code getUpdateTag}, so slots and burn progress reach the client only through
 * {@code FurnaceMenu} while the GUI is open. The lit look comes from the block state, not the
 * block entity. An all-empty read is therefore {@link ContentsState#UNKNOWN}, not empty.
 */
public final class FurnaceBlockEntityAdapter implements BlockEntityAdapter
{
    /** A live read reflects this instant, so it is an observation of age zero. */
    private static final long LIVE_READ_AGE_MILLIS = 0L;

    private static final int SLOT_INPUT = 0;
    private static final int SLOT_FUEL = 1;
    private static final int SLOT_RESULT = 2;

    private final ContainerObservationCache observations;

    public FurnaceBlockEntityAdapter(ContainerObservationCache observations)
    {
        this.observations = Objects.requireNonNull(observations, "observations");
    }

    @Override
    public boolean supports(BlockEntity blockEntity)
    {
        return blockEntity instanceof AbstractFurnaceBlockEntity;
    }

    @Override
    public BlockEntitySnapshot toSnapshot(BlockEntity blockEntity)
    {
        AbstractFurnaceBlockEntity furnace = (AbstractFurnaceBlockEntity) blockEntity;
        String type = BlockEntityIds.typeId(blockEntity);
        BlockPos pos = blockEntity.getBlockPos();
        List<InventoryEntry> contents = new ArrayList<>(3);
        addSlot(contents, furnace, SLOT_INPUT);
        addSlot(contents, furnace, SLOT_FUEL);
        addSlot(contents, furnace, SLOT_RESULT);

        if (!contents.isEmpty())
        {
            return BlockEntitySnapshot.observed(
                    type, pos.getX(), pos.getY(), pos.getZ(), buildSummary(type, furnace),
                    LIVE_READ_AGE_MILLIS, contents);
        }

        long now = System.currentTimeMillis();
        ContainerObservationCache.Observation seen = observations.find(blockEntity, now);
        if (seen != null)
        {
            String summary = type + " holding " + seen.totalStacks() + " stack(s)";
            return BlockEntitySnapshot.observed(
                    type, pos.getX(), pos.getY(), pos.getZ(), summary,
                    seen.ageMillis(now), seen.contents());
        }

        return BlockEntitySnapshot.unknown(type, pos.getX(), pos.getY(), pos.getZ(), type + " present");
    }

    private static void addSlot(List<InventoryEntry> contents, AbstractFurnaceBlockEntity furnace, int slot)
    {
        ItemStack stack = furnace.getItem(slot);
        if (stack.isEmpty())
        {
            return;
        }
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (itemId == null)
        {
            return;
        }
        contents.add(new InventoryEntry(itemId.toString(), stack.getCount()));
    }

    /**
     * Describes the furnace only. Observability is carried by
     * {@link ContentsState}, so the summary must not restate it.
     */
    private static String buildSummary(String type, AbstractFurnaceBlockEntity furnace)
    {
        String input = describe(furnace.getItem(SLOT_INPUT));
        String fuel = describe(furnace.getItem(SLOT_FUEL));
        String result = describe(furnace.getItem(SLOT_RESULT));
        return type + " smelting input=" + input + " fuel=" + fuel + " result=" + result;
    }

    private static String describe(ItemStack stack)
    {
        if (stack.isEmpty())
        {
            return "empty";
        }
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (itemId == null)
        {
            return "unknown";
        }
        return itemId + " x" + stack.getCount();
    }
}
