package com.mctutor.agent.skill.inventory;

import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Direct inventory operations on the companion. Each returns what actually moved so callers can
 * verify against counts instead of trusting intent.
 */
public final class InventoryOps
{
    private InventoryOps()
    {
    }

    /** Moves the first backpack stack of {@code item} into the main hand, stowing what was held. */
    public static boolean equip(CompanionEntity companion, Item item)
    {
        if (companion.mainHand().is(item))
        {
            return true;
        }
        Container pack = companion.backpack();
        for (int i = 0; i < pack.getContainerSize(); i++)
        {
            ItemStack stack = pack.getItem(i);
            if (stack.is(item))
            {
                ItemStack previous = companion.mainHand();
                companion.setItemSlot(EquipmentSlot.MAINHAND, stack);
                pack.setItem(i, previous);
                return true;
            }
        }
        return false;
    }

    /** Equips this exact stack if it is in the backpack (identity match). */
    public static boolean equipStack(CompanionEntity companion, ItemStack wanted)
    {
        if (companion.mainHand() == wanted)
        {
            return true;
        }
        Container pack = companion.backpack();
        for (int i = 0; i < pack.getContainerSize(); i++)
        {
            if (pack.getItem(i) == wanted)
            {
                ItemStack previous = companion.mainHand();
                companion.setItemSlot(EquipmentSlot.MAINHAND, wanted);
                pack.setItem(i, previous);
                return true;
            }
        }
        return false;
    }

    /** Puts the held item back in the backpack. False (and nothing changes) when there is no room. */
    public static boolean unequip(CompanionEntity companion)
    {
        ItemStack held = companion.mainHand();
        if (held.isEmpty())
        {
            return true;
        }
        if (!companion.backpack().canAddItem(held))
        {
            return false;
        }
        ItemStack rest = companion.backpack().addItem(held.copy());
        companion.setItemSlot(EquipmentSlot.MAINHAND, rest);
        return rest.isEmpty();
    }

    /** Removes up to {@code count} of {@code item} from the backpack, returning what was removed. */
    public static ItemStack take(Container from, Item item, int count)
    {
        ItemStack taken = ItemStack.EMPTY;
        for (int i = 0; i < from.getContainerSize() && (taken.isEmpty() || taken.getCount() < count); i++)
        {
            ItemStack stack = from.getItem(i);
            if (!stack.is(item))
            {
                continue;
            }
            if (!taken.isEmpty() && !ItemStack.isSameItemSameTags(taken, stack))
            {
                continue;
            }
            int want = count - (taken.isEmpty() ? 0 : taken.getCount());
            ItemStack part = from.removeItem(i, want);
            if (taken.isEmpty())
            {
                taken = part;
            }
            else
            {
                taken.grow(part.getCount());
            }
        }
        from.setChanged();
        return taken;
    }

    /** Inserts as much of {@code stack} as fits into {@code into}; returns the remainder. */
    public static ItemStack insert(Container into, ItemStack stack)
    {
        ItemStack rest = stack.copy();
        for (int i = 0; i < into.getContainerSize() && !rest.isEmpty(); i++)
        {
            ItemStack slot = into.getItem(i);
            if (slot.isEmpty())
            {
                if (into.canPlaceItem(i, rest))
                {
                    int move = Math.min(rest.getCount(), Math.min(into.getMaxStackSize(), rest.getMaxStackSize()));
                    into.setItem(i, rest.split(move));
                }
            }
            else if (ItemStack.isSameItemSameTags(slot, rest) && slot.getCount() < slot.getMaxStackSize())
            {
                int move = Math.min(rest.getCount(), slot.getMaxStackSize() - slot.getCount());
                slot.grow(move);
                rest.shrink(move);
            }
        }
        into.setChanged();
        return rest;
    }

    public static int count(Container container, Item item)
    {
        return container.countItem(item);
    }

    /** Item counts across backpack and main hand, for reports and the planner. */
    public static Map<Item, Integer> summary(CompanionEntity companion)
    {
        Map<Item, Integer> totals = new LinkedHashMap<>();
        Optional.of(companion.mainHand()).filter(s -> !s.isEmpty())
                .ifPresent(s -> totals.merge(s.getItem(), s.getCount(), Integer::sum));
        for (int i = 0; i < companion.backpack().getContainerSize(); i++)
        {
            ItemStack stack = companion.backpack().getItem(i);
            if (!stack.isEmpty())
            {
                totals.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        return totals;
    }

    public static String describe(CompanionEntity companion)
    {
        StringBuilder out = new StringBuilder();
        ItemStack held = companion.mainHand();
        out.append("holding ").append(held.isEmpty() ? "nothing" : held.getCount() + "x " + itemId(held.getItem())
                + (held.isDamageableItem() ? " (durability " + (held.getMaxDamage() - held.getDamageValue())
                + "/" + held.getMaxDamage() + ")" : ""));
        out.append("; backpack ").append(companion.freeSlots()).append('/').append(companion.backpack().getContainerSize())
                .append(" slots free");
        Map<Item, Integer> totals = summary(companion);
        if (!totals.isEmpty())
        {
            out.append("; items: ");
            totals.forEach((item, n) -> out.append(n).append("x ").append(itemId(item)).append(", "));
            out.setLength(out.length() - 2);
        }
        return out.toString();
    }

    public static String itemId(Item item)
    {
        return net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item).toString();
    }
}
