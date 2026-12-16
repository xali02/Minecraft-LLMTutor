package com.mctutor.client;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * The client settings in {@code config/mctutor-client.toml}: {@code bookSounds} turns the quest
 * book's own sounds (page turns, clicks, hover ticks, quest and lesson completion) on or off. The
 * book's Sounds button changes it too.
 */
public final class ClientSettings
{
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue BOOK_SOUNDS;

    static
    {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        BOOK_SOUNDS = builder.comment("Play the quest book's sounds: page turns, clicks, hover ticks, quest and lesson completion")
                .define("bookSounds", true);
        SPEC = builder.build();
    }

    private ClientSettings()
    {
    }

    /** {@code true} when the book's sounds play; also before the config file is loaded. */
    public static boolean sounds()
    {
        try
        {
            return BOOK_SOUNDS.get();
        }
        catch (IllegalStateException notLoaded)
        {
            return true;
        }
    }

    /** Turns the book's sounds on or off and writes the config file. */
    public static void setSounds(boolean on)
    {
        try
        {
            BOOK_SOUNDS.set(on);
            BOOK_SOUNDS.save();
        }
        catch (IllegalStateException notLoaded)
        {
            // no config file yet: nothing to change
        }
    }
}
