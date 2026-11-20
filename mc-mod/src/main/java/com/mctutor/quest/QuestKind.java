package com.mctutor.quest;

/** How a quest is checked. The target id names an item, dimension, advancement, block or entity. */
public enum QuestKind
{
    /** Have {@code count} of the item in the inventory. */
    OBTAIN_ITEM,
    /** Craft the item at least once. */
    CRAFT_ITEM,
    /** Enter the dimension. */
    VISIT_DIMENSION,
    /** Earn the advancement. */
    ADVANCEMENT,
    /** Right-click the block. */
    USE_BLOCK,
    /** Kill the entity type. */
    KILL_ENTITY,
    /** Read and tick off by hand. */
    READ;

    /** {@code true} when the target id is an item id (icons, recipes and inventory checks use it). */
    public boolean targetsItem()
    {
        return this == OBTAIN_ITEM || this == CRAFT_ITEM;
    }
}
