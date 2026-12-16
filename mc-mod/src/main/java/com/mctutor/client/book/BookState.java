package com.mctutor.client.book;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.QuestGraph;

import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Where the quest book was left in one world, and whether the objective line is pinned to the
 * HUD. Saved as {@code {"page": "lesson", "chapter": "<mod id>", "lesson": "<name>", "lessonIndex": 0,
 * "quest": "<quest id>", "hud": false, "seen": ["<quest id>"]}}; the lesson is kept by name and
 * index, since a rebuilt graph can rename or move lessons.
 *
 * @param chapter     mod id of the open chapter, empty for none
 * @param lesson      name of the open lesson, empty for none
 * @param lessonIndex index of the open lesson, used when no lesson has the name any more
 * @param quest       id of the selected quest, empty for none
 * @param hud         {@code true} when the current objective is shown on the HUD
 * @param seen        ids of the quests the book has shown as available ({@link Unlocks}); {@code null}
 *                    before the book was first opened in this world
 */
public record BookState(Page page, String chapter, String lesson, int lessonIndex, String quest, boolean hud,
                        Set<String> seen)
{
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static final BookState EMPTY = new BookState(Page.CHAPTER, "", "", 0, "", false);

    /** The page the book shows: a chapter's lesson list, one lesson's path and quest card, or the pack map. */
    public enum Page
    {
        CHAPTER,
        LESSON,
        MAP
    }

    /** A saved state checked against a graph: the chapter and quest exist, the lesson index is in range. */
    public record Resolved(Page page, String chapter, int lesson, String quest)
    {
    }

    public BookState
    {
        page = page == null ? Page.CHAPTER : page;
        chapter = chapter == null ? "" : chapter;
        lesson = lesson == null ? "" : lesson;
        lessonIndex = Math.max(0, lessonIndex);
        quest = quest == null ? "" : quest;
        seen = seen == null ? null : Set.copyOf(seen);
    }

    public BookState(Page page, String chapter, String lesson, int lessonIndex, String quest, boolean hud)
    {
        this(page, chapter, lesson, lessonIndex, quest, hud, null);
    }

    public BookState withHud(boolean on)
    {
        return new BookState(page, chapter, lesson, lessonIndex, quest, on, seen);
    }

    public BookState withSeen(Set<String> ids)
    {
        return new BookState(page, chapter, lesson, lessonIndex, quest, hud, ids);
    }

    /**
     * This state in {@code graph}: a selected quest that still exists decides the chapter and
     * lesson (it may have moved); otherwise the chapter, if it exists, and its lesson by name, else
     * by index. Empty when neither the quest nor the chapter exists, except on the map page.
     */
    public Optional<Resolved> resolve(QuestGraph graph)
    {
        Optional<BookIndex.Location> where = BookIndex.locate(graph, quest);
        if (where.isPresent())
        {
            return Optional.of(new Resolved(page == Page.MAP ? Page.MAP : Page.LESSON, where.get().chapterId(),
                    where.get().lesson(), quest));
        }
        Optional<Chapter> open = chapter.isEmpty() ? Optional.empty() : graph.chapter(chapter);
        if (open.isEmpty())
        {
            return page == Page.MAP ? Optional.of(new Resolved(Page.MAP, null, 0, null)) : Optional.empty();
        }
        int named = BookIndex.lessonNamed(open.get(), lesson);
        int index = named >= 0 ? named : Math.min(lessonIndex, BookIndex.lessons(open.get()).size() - 1);
        return Optional.of(new Resolved(page, chapter, index, null));
    }

    public String toJson()
    {
        JsonObject root = new JsonObject();
        root.addProperty("page", page.name().toLowerCase(Locale.ROOT));
        root.addProperty("chapter", chapter);
        root.addProperty("lesson", lesson);
        root.addProperty("lessonIndex", lessonIndex);
        root.addProperty("quest", quest);
        root.addProperty("hud", hud);
        if (seen != null)
        {
            JsonArray ids = new JsonArray();
            new TreeSet<>(seen).forEach(ids::add);
            root.add("seen", ids);
        }
        return GSON.toJson(root);
    }

    /** Reads {@link #toJson}'s form; missing or unreadable fields take their defaults, unreadable text gives {@link #EMPTY}. */
    public static BookState fromJson(String json)
    {
        try
        {
            JsonElement parsed = JsonParser.parseString(json == null ? "" : json);
            if (!parsed.isJsonObject())
            {
                return EMPTY;
            }
            JsonObject root = parsed.getAsJsonObject();
            Page page = Page.CHAPTER;
            try
            {
                page = Page.valueOf(string(root, "page").toUpperCase(Locale.ROOT));
            }
            catch (IllegalArgumentException unknown)
            {
                // keep the chapter page
            }
            int index = 0;
            try
            {
                index = root.has("lessonIndex") ? root.get("lessonIndex").getAsInt() : 0;
            }
            catch (RuntimeException notANumber)
            {
                // keep the first lesson
            }
            boolean hud = root.has("hud") && root.get("hud").isJsonPrimitive() && root.get("hud").getAsBoolean();
            return new BookState(page, string(root, "chapter"), string(root, "lesson"), index, string(root, "quest"), hud,
                    seen(root));
        }
        catch (RuntimeException error)
        {
            return EMPTY;
        }
    }

    private static Set<String> seen(JsonObject root)
    {
        JsonElement value = root.get("seen");
        if (value == null || !value.isJsonArray())
        {
            return null;
        }
        Set<String> out = new HashSet<>();
        for (JsonElement id : value.getAsJsonArray())
        {
            if (id.isJsonPrimitive())
            {
                out.add(id.getAsString());
            }
        }
        return out;
    }

    private static String string(JsonObject root, String key)
    {
        JsonElement value = root.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }
}
