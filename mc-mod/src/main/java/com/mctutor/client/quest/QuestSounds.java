package com.mctutor.client.quest;

import com.mctutor.client.ClientSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/**
 * The quest book's sounds, all vanilla sound events played as interface sounds (master volume,
 * not positioned in the world). Silent while {@link ClientSettings#sounds} is off.
 */
public final class QuestSounds
{
    private QuestSounds()
    {
    }

    /** Opening the book, a chapter, a lesson or the pack map, or going back a page. */
    public static void pageTurn()
    {
        play(SoundEvents.BOOK_PAGE_TURN, 1.0f, 1.0f);
    }

    /** Selecting a quest or ticking a checklist line. */
    public static void click()
    {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f, 0.25f);
    }

    /** The mouse coming onto a node: a quiet, high tick. */
    public static void hover()
    {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.8f, 0.08f);
    }

    /** A quest completed. */
    public static void questDone()
    {
        play(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.4f, 0.7f);
    }

    /** A lesson completed: every one of its quests done. */
    public static void lessonDone()
    {
        play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.8f);
    }

    private static void play(SoundEvent sound, float pitch, float volume)
    {
        if (ClientSettings.sounds())
        {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
        }
    }
}
