package com.mctutor.client.book;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/** Wraps a title into a few lines of a given width, measured by any width function (the game font's in the book). */
public final class TextWrap
{
    public static final String ELLIPSIS = "...";

    private TextWrap()
    {
    }

    /**
     * At most {@code maxLines} lines no wider than {@code maxWidth}: broken between words, or inside
     * a word too long for a line. When text is left over, the last line ends with "...".
     */
    public static List<String> wrap(String text, int maxWidth, ToIntFunction<String> width, int maxLines)
    {
        List<String> lines = new ArrayList<>();
        String rest = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        if (rest.isEmpty() || maxLines <= 0)
        {
            return lines;
        }
        int limit = Math.max(1, maxWidth);
        while (!rest.isEmpty())
        {
            if (lines.size() == maxLines - 1)
            {
                lines.add(ellipsize(rest, limit, width));
                break;
            }
            int cut = breakPoint(rest, limit, width);
            lines.add(rest.substring(0, cut).strip());
            rest = rest.substring(cut).strip();
        }
        return lines;
    }

    /** {@code text} when it fits, else its longest start that fits with "..." after it. */
    public static String ellipsize(String text, int maxWidth, ToIntFunction<String> width)
    {
        if (width.applyAsInt(text) <= maxWidth)
        {
            return text;
        }
        int n = longestFitting(text, maxWidth, width, ELLIPSIS);
        return n == 0 ? ELLIPSIS : text.substring(0, n).stripTrailing() + ELLIPSIS;
    }

    /** Where the first line ends: after the last word that fits, else inside the first word (at least one character). */
    private static int breakPoint(String text, int maxWidth, ToIntFunction<String> width)
    {
        if (width.applyAsInt(text) <= maxWidth)
        {
            return text.length();
        }
        int fits = Math.max(1, longestFitting(text, maxWidth, width, ""));
        int space = text.lastIndexOf(' ', fits);
        return space > 0 ? space : fits;
    }

    /** The largest {@code n} for which the first {@code n} characters plus {@code suffix} fit; widths grow with length. */
    private static int longestFitting(String text, int maxWidth, ToIntFunction<String> width, String suffix)
    {
        int low = 0;
        int high = text.length();
        while (low < high)
        {
            int mid = (low + high + 1) / 2;
            if (width.applyAsInt(text.substring(0, mid) + suffix) <= maxWidth)
            {
                low = mid;
            }
            else
            {
                high = mid - 1;
            }
        }
        return low;
    }
}
