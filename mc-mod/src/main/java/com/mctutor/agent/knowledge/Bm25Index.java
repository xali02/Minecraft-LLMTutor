package com.mctutor.agent.knowledge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A small in-memory BM25 index. Pure Java so it is unit-tested without the game. Tokens are
 * lower-case words split on anything that is not a letter or digit (so {@code minecraft:raw_iron}
 * yields {@code minecraft raw iron}), with a light plural strip; CJK text is indexed as
 * overlapping character pairs so Chinese queries match Chinese text.
 */
public final class Bm25Index<T>
{
    private static final double K1 = 1.2;
    private static final double B = 0.75;

    public record Hit<T>(T doc, double score)
    {
    }

    private record Entry<T>(T doc, Map<String, Integer> terms, int length)
    {
    }

    private final List<Entry<T>> entries = new ArrayList<>();
    private final Map<String, Integer> documentFrequency = new HashMap<>();
    private long totalLength;

    public void add(T doc, String text)
    {
        Map<String, Integer> terms = new HashMap<>();
        List<String> tokens = tokenize(text);
        tokens.forEach(t -> terms.merge(t, 1, Integer::sum));
        terms.keySet().forEach(t -> documentFrequency.merge(t, 1, Integer::sum));
        entries.add(new Entry<>(doc, terms, tokens.size()));
        totalLength += tokens.size();
    }

    public int size()
    {
        return entries.size();
    }

    /** Every document, in insertion order. */
    public List<T> documents()
    {
        return entries.stream().map(Entry::doc).toList();
    }

    public List<Hit<T>> search(String query, int limit)
    {
        List<String> terms = tokenize(query).stream().distinct().toList();
        if (terms.isEmpty() || entries.isEmpty())
        {
            return List.of();
        }
        double average = (double) totalLength / entries.size();
        List<Hit<T>> hits = new ArrayList<>();
        for (Entry<T> entry : entries)
        {
            double score = 0;
            for (String term : terms)
            {
                Integer tf = entry.terms().get(term);
                if (tf == null)
                {
                    continue;
                }
                int df = documentFrequency.getOrDefault(term, 0);
                double idf = Math.log(1 + (entries.size() - df + 0.5) / (df + 0.5));
                score += idf * tf * (K1 + 1) / (tf + K1 * (1 - B + B * entry.length() / average));
            }
            if (score > 0)
            {
                hits.add(new Hit<>(entry.doc(), score));
            }
        }
        hits.sort(Comparator.comparingDouble((Hit<T> h) -> h.score()).reversed());
        return hits.size() > limit ? List.copyOf(hits.subList(0, limit)) : List.copyOf(hits);
    }

    public static List<String> tokenize(String text)
    {
        List<String> out = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        String lower = text.toLowerCase(Locale.ROOT);
        char previousCjk = 0;
        for (int i = 0; i < lower.length(); i++)
        {
            char c = lower.charAt(i);
            if (isCjk(c))
            {
                flush(word, out);
                if (previousCjk != 0)
                {
                    out.add("" + previousCjk + c);
                }
                else if (i + 1 >= lower.length() || !isCjk(lower.charAt(i + 1)))
                {
                    out.add(String.valueOf(c));
                }
                previousCjk = c;
                continue;
            }
            previousCjk = 0;
            if (Character.isLetterOrDigit(c))
            {
                word.append(c);
            }
            else
            {
                flush(word, out);
            }
        }
        flush(word, out);
        return out;
    }

    private static void flush(StringBuilder word, List<String> out)
    {
        if (word.isEmpty())
        {
            return;
        }
        String w = word.toString();
        word.setLength(0);
        if (w.length() > 3 && w.endsWith("ies"))
        {
            w = w.substring(0, w.length() - 3) + "y";
        }
        else if (w.length() > 3 && w.endsWith("es") && (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes")))
        {
            w = w.substring(0, w.length() - 2);
        }
        else if (w.length() > 3 && w.endsWith("s") && !w.endsWith("ss"))
        {
            w = w.substring(0, w.length() - 1);
        }
        out.add(w);
    }

    private static boolean isCjk(char c)
    {
        return Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN;
    }
}
