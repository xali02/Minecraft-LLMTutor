package com.mctutor.knowledge.guide;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A mod's progression tutorial: the {@value GuideLibrary#TUTORIAL_FILE} file of its guide folder,
 * written from the mod's wiki like the other guide notes. Each {@code ## } heading is a stage; the
 * prose under it is the stage's intro, and each line {@code - `modid:item`: note} is a step, in
 * the order a player makes them. The quest builder takes a mod's quests, sections and order from
 * its tutorial when it has one; the file is also indexed as ordinary guide passages.
 */
public record Tutorial(String modId, List<Stage> stages)
{
    private static final Pattern STEP = Pattern.compile("^[-*]\\s+`([a-z0-9_.-]+:[a-z0-9_/.-]+)`\\s*[:：—-]?\\s*(.*)$");

    public Tutorial
    {
        stages = stages == null ? List.of() : List.copyOf(stages);
    }

    /** One stage: a section of the chapter. */
    public record Stage(String name, String intro, List<Step> steps)
    {
        public Stage
        {
            intro = intro == null ? "" : intro.trim();
            steps = steps == null ? List.of() : List.copyOf(steps);
        }
    }

    /** One step: an item to make, and why or how, in the tutorial's words. */
    public record Step(String item, String note)
    {
        public Step
        {
            note = note == null ? "" : note.trim();
        }
    }

    /** Tutorials by mod id. */
    public interface Source
    {
        /** The tutorial of {@code modId}, or null. */
        Tutorial of(String modId);

        Source NONE = modId -> null;
    }

    /** Every step of every stage, in order. */
    public List<Step> steps()
    {
        List<Step> out = new ArrayList<>();
        stages.forEach(s -> out.addAll(s.steps()));
        return out;
    }

    public static Tutorial parse(String modId, String content)
    {
        String body = content.replace("\r\n", "\n");
        if (body.startsWith("---\n"))
        {
            int end = body.indexOf("\n---", 4);
            body = end < 0 ? body : body.substring(body.indexOf('\n', end + 1) + 1);
        }
        List<Stage> stages = new ArrayList<>();
        String name = null;
        StringBuilder intro = new StringBuilder();
        List<Step> steps = new ArrayList<>();
        for (String raw : body.split("\n"))
        {
            String line = raw.strip();
            if (line.startsWith("## "))
            {
                if (name != null)
                {
                    stages.add(new Stage(name, intro.toString(), steps));
                }
                name = line.substring(3).trim();
                intro = new StringBuilder();
                steps = new ArrayList<>();
                continue;
            }
            if (name == null || line.isEmpty() || line.startsWith("#"))
            {
                continue;
            }
            Matcher m = STEP.matcher(line);
            if (m.matches())
            {
                steps.add(new Step(m.group(1).toLowerCase(Locale.ROOT), m.group(2)));
            }
            else if (steps.isEmpty())
            {
                intro.append(intro.length() == 0 ? "" : " ").append(line);
            }
        }
        if (name != null)
        {
            stages.add(new Stage(name, intro.toString(), steps));
        }
        return new Tutorial(modId, stages.stream().filter(s -> !s.steps().isEmpty()).toList());
    }
}
