package com.mctutor.agent.memory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cheap, offline extraction of facts worth remembering from what the user says, in English and
 * Chinese: their name, likes and dislikes, standing instructions ("always...", "don't..."), and
 * explicit "remember ..." requests. The LLM adds its own condensed memories on top; this keeps
 * the basics working with no model call at all.
 */
public final class FactExtractor
{
    public record Extracted(String key, String text)
    {
    }

    private record Rule(Pattern pattern, String keyPrefix, String template)
    {
    }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final List<Rule> RULES = List.of(
            new Rule(Pattern.compile("\\b(?:my name is|call me|i am called|i'm called)\\s+([\\p{L}0-9_]{2,24})", FLAGS), "user.name", "The user's name is %s."),
            new Rule(Pattern.compile("(?:我叫|叫我|我的名字是)([\\p{L}0-9_]{1,12})", FLAGS), "user.name", "The user's name is %s."),
            new Rule(Pattern.compile("\\bi (?:really )?(?:like|love|enjoy|prefer)\\s+([^.,!?]{2,60})", FLAGS), "likes.", "The user likes %s."),
            new Rule(Pattern.compile("我(?:很|最|特别)?(?:喜欢|爱|偏好)([^，。！？,.!?]{1,30})", FLAGS), "likes.", "The user likes %s."),
            new Rule(Pattern.compile("\\bi (?:don't|do not|hate|dislike) (?:like )?([^.,!?]{2,60})", FLAGS), "dislikes.", "The user dislikes %s."),
            new Rule(Pattern.compile("我(?:不喜欢|讨厌)([^，。！？,.!?]{1,30})", FLAGS), "dislikes.", "The user dislikes %s."),
            new Rule(Pattern.compile("(?<!\\bi )\\b((?:always|never|please don't|don't|do not)\\s+[^.!?]{3,80})", FLAGS), "rule.", "Standing instruction: %s."),
            new Rule(Pattern.compile("((?:永远不要|不要再|总是|一定要)[^。！？.!?]{2,40})", FLAGS), "rule.", "Standing instruction: %s."),
            new Rule(Pattern.compile("\\bremember (?:that )?([^.!?]{3,120})", FLAGS), "note.", "%s."),
            new Rule(Pattern.compile("(?:记住|记得)([^。！？.!?]{2,60})", FLAGS), "note.", "%s。"));

    private FactExtractor()
    {
    }

    public static List<Extracted> extract(String message)
    {
        List<Extracted> out = new ArrayList<>();
        for (Rule rule : RULES)
        {
            Matcher m = rule.pattern().matcher(message);
            while (m.find())
            {
                String value = m.group(1).trim();
                if (value.isEmpty())
                {
                    continue;
                }
                String key = rule.keyPrefix().endsWith(".") ? rule.keyPrefix() + slug(value) : rule.keyPrefix();
                String text = String.format(Locale.ROOT, rule.template(), value);
                out.add(new Extracted(key, text));
            }
        }
        return out;
    }

    private static String slug(String value)
    {
        String s = value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}0-9]+", "_").replaceAll("^_|_$", "");
        return s.length() > 32 ? s.substring(0, 32) : s;
    }
}
