package com.mctutor.client.context.activity;

/**
 * Category of a player activity recorded in {@link ActivityLog}.
 */
public enum ActivityType{
    MINE_BLOCK,
    KILL_ENTITY,
    CRAFT_ITEM,
    /** A block's screen was opened; the subject is the block id. */
    OPEN_CONTAINER,
    CHANGE_DIMENSION,
    USE_BLOCK,
    DEATH,
    /** A block was placed; the subject is the block id, the detail its position {@code x,y,z}. */
    PLACE_BLOCK,
    /** An item was used on a block; the subject is the block id, the detail the item id. */
    INTERACT
}
