package com.mctutor.client.knowledge;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Process-wide holder for the currently loaded {@link KnowledgeIndex}.
 * Export replaces it; query loads from disk on first use if empty.
 */
public final class KnowledgeStore
{
    private static volatile KnowledgeIndex current;

    private KnowledgeStore()
    {
    }

    public static void set(KnowledgeIndex index)
    {
        current = index;
    }

    public static Optional<KnowledgeIndex> get()
    {
        return Optional.ofNullable(current);
    }

    /**
     * Returns the in-memory index, or loads {@code dir} and remembers it.
     */
    public static KnowledgeIndex getOrLoad(Path dir) throws IOException
    {
        KnowledgeIndex index = current;
        if (index != null)
        {
            return index;
        }
        index = KnowledgeIndex.load(dir);
        current = index;
        return index;
    }

    public static void clear()
    {
        current = null;
    }
}
