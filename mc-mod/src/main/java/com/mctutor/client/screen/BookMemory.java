package com.mctutor.client.screen;

import com.mctutor.client.book.BookState;
import com.mctutor.client.book.BookStore;
import com.mctutor.client.quest.QuestClient;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.Objects;

/**
 * The quest book's position and the pinned objective flag for the world the player is in, read
 * from {@code config/mctutor/book/<world>.json} on first use in a world and written when the book
 * closes or the flag changes. Client thread only.
 */
public final class BookMemory
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static String world;
    private static BookState state = BookState.EMPTY;

    private BookMemory()
    {
    }

    private static BookStore store()
    {
        return new BookStore(QuestClient.configDir().resolve("book"));
    }

    public static BookState state()
    {
        String current = QuestClient.worldKey();
        if (!Objects.equals(current, world))
        {
            world = current;
            state = current == null ? BookState.EMPTY : store().load(current);
        }
        return state;
    }

    static void update(BookState next)
    {
        state();
        state = next;
    }

    static void save()
    {
        state();
        if (world == null)
        {
            return;
        }
        try
        {
            store().save(world, state);
        }
        catch (IOException error)
        {
            LOGGER.warn("Could not save the quest book position", error);
        }
    }

    /** {@code true} when the current objective is pinned to the HUD. */
    public static boolean hud()
    {
        return state().hud();
    }

    /** Pins or unpins the objective line and saves the choice. */
    public static void toggleHud()
    {
        update(state().withHud(!hud()));
        save();
    }
}
