package com.mctutor.agent.knowledge.guide;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Splits a guide markdown file into {@link GuideSection}s.
 *
 * <p>A file may start with front matter between two {@code ---} lines holding {@code title:},
 * {@code sources:} and {@code aliases:} (comma-separated values). The body is cut at every
 * {@code ## } heading; a section longer than {@link #MAX_SECTION_CHARS} is cut again at paragraph
 * breaks so each passage stays small enough for a prompt.
 */
public final class GuideParser
{
    public static final int MAX_SECTION_CHARS = 900;

    private GuideParser()
    {
    }

    public static List<GuideSection> parse(String modId, String fileName, String content)
    {
        String text = content.replace("\r\n", "\n").replace('\r', '\n');
        if (text.startsWith("﻿"))
        {
            text = text.substring(1);
        }
        String title = fileName.replaceAll("\\.md$", "").replace('-', ' ').replace('_', ' ');
        List<String> sources = List.of();
        List<String> aliases = List.of();
        if (text.startsWith("---\n"))
        {
            int end = text.indexOf("\n---", 4);
            if (end > 0)
            {
                for (String line : text.substring(4, end).split("\n"))
                {
                    int colon = line.indexOf(':');
                    if (colon < 0)
                    {
                        continue;
                    }
                    String key = line.substring(0, colon).trim().toLowerCase(java.util.Locale.ROOT);
                    String value = line.substring(colon + 1).trim();
                    switch (key)
                    {
                        case "title" -> title = value.isEmpty() ? title : value;
                        case "sources" -> sources = list(value);
                        case "aliases" -> aliases = list(value);
                        default -> { }
                    }
                }
                int bodyStart = text.indexOf('\n', end + 1);
                text = bodyStart < 0 ? "" : text.substring(bodyStart + 1);
            }
        }
        List<GuideSection> sections = new ArrayList<>();
        String heading = "";
        StringBuilder body = new StringBuilder();
        for (String line : text.split("\n", -1))
        {
            if (line.startsWith("## "))
            {
                flush(sections, modId, title, heading, body.toString(), sources, aliases);
                heading = line.substring(3).trim();
                body.setLength(0);
            }
            else if (line.startsWith("# ") && sections.isEmpty() && body.toString().isBlank())
            {
                title = title.equals(fileName.replaceAll("\\.md$", "").replace('-', ' ').replace('_', ' '))
                        ? line.substring(2).trim() : title;
            }
            else
            {
                body.append(line).append('\n');
            }
        }
        flush(sections, modId, title, heading, body.toString(), sources, aliases);
        return sections;
    }

    private static void flush(List<GuideSection> out, String modId, String title, String heading, String body,
                              List<String> sources, List<String> aliases)
    {
        String trimmed = body.strip();
        if (trimmed.isEmpty())
        {
            return;
        }
        StringBuilder part = new StringBuilder();
        for (String paragraph : trimmed.split("\n\\s*\n"))
        {
            if (!part.isEmpty() && part.length() + paragraph.length() > MAX_SECTION_CHARS)
            {
                out.add(new GuideSection(modId, title, heading, part.toString().strip(), sources, aliases));
                part.setLength(0);
            }
            part.append(paragraph.strip()).append("\n\n");
        }
        if (!part.toString().isBlank())
        {
            out.add(new GuideSection(modId, title, heading, part.toString().strip(), sources, aliases));
        }
    }

    private static List<String> list(String value)
    {
        return Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
