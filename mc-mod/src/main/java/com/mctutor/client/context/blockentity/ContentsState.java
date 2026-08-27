package com.mctutor.client.context.blockentity;

/**
 * Trustworthiness of {@link BlockEntitySnapshot#contents()}.
 *
 * <p>The client rarely has a real view of block-entity inventories: Forge docs,
 * "Block Entities &rarr; Synchronizing the Data to the Client", note that inventories are
 * normally left out of the chunk update tag and synchronized through
 * {@code AbstractContainerMenu} only while the GUI is open. An empty client-side read
 * therefore does not prove the container is empty.
 *
 * <p>Only two states are meaningful client-side: either the contents were observed at some
 * point, or they were never observable. Genuine emptiness needs no state of its own — it is
 * {@link #OBSERVED} with an empty content list.
 */
public enum ContentsState
{
    /**
     * The contents were actually seen, either by a live read or from a cached observation
     * made when the player had the container open. Age is carried separately by
     * {@link BlockEntitySnapshot#observedAgeMillis()} so the consumer can weigh staleness.
     */
    OBSERVED,

    /**
     * The block entity can hold items but the client has never had a synchronized view of
     * them. Distinct from an empty container: nothing is known either way.
     */
    UNKNOWN
}
