package com.mctutor.quest;

import com.mctutor.knowledge.guide.GuideSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Offline how-to text for skeleton quests from the mod guides (notes written from each mod's
 * wiki, CurseForge page and mcmod.cn). For each quest the best guide passages of its mod are
 * searched by the quest's title and id; the passage that names the quest's subject best (in its
 * heading, then at the start of a sentence, then anywhere) gives up to two sentences from there, and its guide and source page become the
 * quest's sources. A passage that never names the subject is not used, so no quest gets an
 * unrelated paragraph.
 */
public final class GuideHowTo
{
    static final int PASSAGES = 6;
    static final int MAX_CHARS = 360;

    /** Guide search for one mod. */
    public interface Search
    {
        List<GuideSection> search(String modId, String query, int limit);

        /** Every guide passage of {@code modId}; empty when the search cannot list them. */
        default List<GuideSection> all(String modId)
        {
            return List.of();
        }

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
        return find(guides, modId, quest, List.of());
    }

    /**
     * @param names other names of the quest's subject, such as the item an advancement shows
     *              ("Crushing Wheel" for "Crushing Time")
     */
    public static Note find(Search guides, String modId, Quest quest, List<String> names)
    {
        String subject = subject(quest);
        if (subject.isBlank())
        {
            return null;
        }
        List<String> terms = new ArrayList<>(List.of(quest.title().toLowerCase(Locale.ROOT), subject));
        names.stream().map(n -> n.toLowerCase(Locale.ROOT)).filter(n -> !terms.contains(n)).forEach(terms::add);
        String query = String.join(" ", terms);
        // Guides write ids in backticks: `create:copper_valve_handle`.
        List<String> all = new ArrayList<>(terms);
        terms.stream().map(t -> t.replace(' ', '_')).filter(t -> !all.contains(t)).forEach(all::add);
        if (quest.kind().targetsItem())
        {
            all.add(quest.target().id().toLowerCase(Locale.ROOT));
        }
        GuideSection best = null;
        String bestText = null;
        int bestStrength = 0;
        for (GuideSection section : guides.search(modId, query, PASSAGES))
        {
            String heading = section.heading().toLowerCase(Locale.ROOT);
            boolean named = all.stream().anyMatch(t -> t.length() >= 3 && heading.contains(t));
            String leading = around(section.text(), all, true);
            String sentences = leading != null ? leading : around(section.text(), all, false);
            int strength = sentences == null ? 0 : (named ? 2 : 0) + (leading != null ? 1 : 0) + 1;
            if (strength > bestStrength)
            {
                best = section;
                bestText = sentences;
                bestStrength = strength;
            }
        }
        if (best == null)
        {
            return null;
        }
        List<String> sources = new ArrayList<>();
        sources.add("guide:" + best.modId() + ": " + best.guide() + (best.heading().isEmpty() ? "" : " > " + best.heading()));
        best.sources().stream().limit(1).forEach(sources::add);
        return new Note(bestText, sources);
    }

    /** What the guide would call the quest's target: "mechanical press" for create:mechanical_press. */
    static String subject(Quest quest)
    {
        String id = quest.target().id();
        String path = id.substring(id.indexOf(':') + 1);
        path = path.substring(path.lastIndexOf('/') + 1);
        return path.replace('_', ' ').toLowerCase(Locale.ROOT).trim();
    }

    static String around(String text, List<String> terms)
    {
        return around(text, terms, false);
    }

    /**
     * Up to two sentences starting at the first one that mentions any of {@code terms} (with
     * {@code leading}, the first one that starts with a term: the sentence is about it, not a
     * recipe that merely uses it); null when none does.
     */
    static String around(String text, List<String> terms, boolean leading)
    {
        String flat = text.replaceAll("\\s+", " ").trim();
        String[] sentences = flat.split("(?<=[.!?。！？])\\s*");
        for (int i = 0; i < sentences.length; i++)
        {
            String lower = sentences[i].toLowerCase(Locale.ROOT).replace("`", "");
            boolean hit = leading
                    ? terms.stream().anyMatch(t -> t.length() >= 3 && (lower.startsWith(t) || lower.startsWith("the " + t)))
                    : terms.stream().anyMatch(t -> t.length() >= 3 && lower.contains(t));
            if (hit)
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
