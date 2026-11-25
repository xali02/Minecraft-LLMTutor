package com.mctutor.quest;

import com.mctutor.knowledge.guide.GuideSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Offline how-to text for skeleton quests from the mod guides (notes written from each mod's
 * wiki, CurseForge page and mcmod.cn). For each quest the best guide passages of its mod are
 * searched by the quest's title and id; the first passage that names the quest's subject gives
 * up to two sentences around the first mention, and its guide and source page become the
 * quest's sources. A passage that never names the subject is not used, so no quest gets an
 * unrelated paragraph.
 */
public final class GuideHowTo
{
    static final int PASSAGES = 3;
    static final int MAX_CHARS = 260;

    /** Guide search for one mod. */
    public interface Search
    {
        List<GuideSection> search(String modId, String query, int limit);

        Search NONE = (modId, query, limit) -> List.of();
    }

    /** A how-to sentence and where it comes from. */
    public record Note(String text, List<String> sources)
    {
    }

    private GuideHowTo()
    {
    }

    public static Note find(Search guides, String modId, Quest quest)
    {
        String subject = subject(quest);
        if (subject.isBlank())
        {
            return null;
        }
        String query = quest.title() + " " + subject;
        for (GuideSection section : guides.search(modId, query, PASSAGES))
        {
            String sentences = around(section.text(), List.of(quest.title().toLowerCase(Locale.ROOT), subject));
            if (sentences != null)
            {
                List<String> sources = new ArrayList<>();
                sources.add("guide:" + section.modId() + ": " + section.guide()
                        + (section.heading().isEmpty() ? "" : " > " + section.heading()));
                section.sources().stream().limit(1).forEach(sources::add);
                return new Note(sentences, sources);
            }
        }
        return null;
    }

    /** The quest with the note appended to its description and its sources, or unchanged without one. */
    public static Quest apply(Search guides, String modId, Quest quest)
    {
        Note note = find(guides, modId, quest);
        if (note == null)
        {
            return quest;
        }
        List<String> sources = new ArrayList<>(quest.sources());
        note.sources().stream().filter(s -> !sources.contains(s)).forEach(sources::add);
        String description = quest.description().isBlank() ? note.text() : quest.description() + "\n" + note.text();
        return quest.withText(quest.title(), description, sources);
    }

    /** What the guide would call the quest's target: "mechanical press" for create:mechanical_press. */
    static String subject(Quest quest)
    {
        String id = quest.target().id();
        String path = id.substring(id.indexOf(':') + 1);
        path = path.substring(path.lastIndexOf('/') + 1);
        return path.replace('_', ' ').toLowerCase(Locale.ROOT).trim();
    }

    /** Up to two sentences starting at the first one that mentions any of {@code terms}; null when none does. */
    static String around(String text, List<String> terms)
    {
        String flat = text.replaceAll("\\s+", " ").trim();
        String[] sentences = flat.split("(?<=[.!?。！？])\\s*");
        for (int i = 0; i < sentences.length; i++)
        {
            String lower = sentences[i].toLowerCase(Locale.ROOT);
            if (terms.stream().anyMatch(t -> t.length() >= 3 && lower.contains(t)))
            {
                String out = sentences[i].trim();
                if (i + 1 < sentences.length && out.length() + sentences[i + 1].length() < MAX_CHARS)
                {
                    out = out + " " + sentences[i + 1].trim();
                }
                return out.length() > MAX_CHARS ? out.substring(0, MAX_CHARS - 1) + "…" : out;
            }
        }
        return null;
    }
}
