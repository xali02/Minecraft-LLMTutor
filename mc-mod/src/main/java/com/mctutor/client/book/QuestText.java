package com.mctutor.client.book;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A quest description as paragraphs for the quest card: one per non-blank line, with the
 * {@code How:}, {@code Guide:} and {@code Next:} lines of the tutorial text recognised (also in
 * markdown bold) so the card can set their label apart.
 */
public final class QuestText
{
    private static final Pattern LABELLED = Pattern.compile("^\\**\\s*(how|guide|next)\\s*:\\s*\\**\\s*(.*)$",
            Pattern.CASE_INSENSITIVE);

    public enum Kind
    {
        TEXT(""),
        HOW("How"),
        GUIDE("Guide"),
        NEXT("Next");

        public final String label;

        Kind(String label)
        {
            this.label = label;
        }
    }

    /** One paragraph: its kind and its text without the label. */
    public record Paragraph(Kind kind, String body)
    {
    }

    private QuestText()
    {
    }

    public static List<Paragraph> paragraphs(String description)
    {
        List<Paragraph> out = new ArrayList<>();
        if (description == null)
        {
            return out;
        }
        for (String raw : description.split("\\R"))
        {
            String line = raw.strip();
            if (line.isEmpty())
            {
                continue;
            }
            Matcher m = LABELLED.matcher(line);
            if (m.matches())
            {
                Kind kind = Kind.valueOf(m.group(1).toUpperCase(java.util.Locale.ROOT));
                String body = m.group(2).strip();
                if (!body.isEmpty())
                {
                    out.add(new Paragraph(kind, body));
                }
                continue;
            }
            out.add(new Paragraph(Kind.TEXT, line));
        }
        return out;
    }
}
