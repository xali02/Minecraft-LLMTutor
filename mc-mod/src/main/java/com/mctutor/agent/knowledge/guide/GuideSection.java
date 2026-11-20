package com.mctutor.agent.knowledge.guide;

import java.util.List;

/**
 * One searchable passage of a mod guide: a "## " section of a markdown file, or a part of a long
 * section.
 *
 * @param modId    mod id of the folder the guide was loaded from
 * @param guide    guide title (front matter {@code title}, or the file name)
 * @param heading  section heading; empty for text before the first heading
 * @param text     section body
 * @param sources  pages the guide was written from (front matter {@code sources})
 * @param aliases  other names for the mod or its content (front matter {@code aliases}), searched but not shown
 */
public record GuideSection(String modId, String guide, String heading, String text, List<String> sources, List<String> aliases)
{
    public GuideSection
    {
        sources = List.copyOf(sources);
        aliases = List.copyOf(aliases);
    }

    /** Compact form for prompts: {@code [guide create: Title > Heading] text}. */
    public String render(int maxChars)
    {
        String label = "[guide " + modId + ": " + guide + (heading.isEmpty() ? "" : " > " + heading) + "] ";
        String body = text.replaceAll("\\s+", " ").trim();
        int room = Math.max(0, maxChars - label.length());
        return label + (body.length() > room ? body.substring(0, Math.max(0, room - 1)) + "…" : body);
    }
}
