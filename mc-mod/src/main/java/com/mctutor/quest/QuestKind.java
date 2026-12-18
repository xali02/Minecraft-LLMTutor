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
    READ,
    /** Place the block. */
    PLACE_BLOCK,
    /** Build the quest's {@link BuildPattern} around its centre block (the target). */
    BUILD,
    /**
     * Use the item {@link QuestTarget#with()} on the target block; with no item, open the block's
     * screen.
     */
    INTERACT,
    /** Finish every one of the quest's {@link SubTask}s. */
    CHECKLIST,
    /**
     * Complete another quest: the target id is that quest's id. Each quest of the main path
     * ({@link MainPath}) points this way at the mod lesson it comes from.
     */
    COMPLETE_QUEST;

    /** {@code true} when the target id is an item id (icons, recipes and inventory checks use it). */
    public boolean targetsItem()
    {
        return this == OBTAIN_ITEM || this == CRAFT_ITEM;
    }

    /** {@code true} when the target id is a block id. */
    public boolean targetsBlock()
    {
        return this == USE_BLOCK || this == PLACE_BLOCK || this == BUILD || this == INTERACT;
    }
}
