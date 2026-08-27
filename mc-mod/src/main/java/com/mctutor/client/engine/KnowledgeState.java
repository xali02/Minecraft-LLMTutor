package com.mctutor.client.engine;

/**
 * How much the prompt may promise about modpack knowledge for one question.
 *
 * <p>Deliberately three plain cases rather than the export machinery itself, so prompt wording
 * stays independent of how knowledge is obtained.
 */
public enum KnowledgeState
{
    /** Lookup tools are on offer and their data matches the running modpack. */
    CURRENT,

    /**
     * Lookup tools are on offer, but their data was captured from a different set of mods and
     * could not be refreshed, so answers built on it need a caveat.
     */
    STALE,

    /** No modpack data at all; specific recipes cannot be verified. */
    UNAVAILABLE
}
