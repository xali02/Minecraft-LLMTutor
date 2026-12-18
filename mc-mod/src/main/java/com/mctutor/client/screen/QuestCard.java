package com.mctutor.client.screen;

import com.mctutor.client.book.BookIndex;
import com.mctutor.client.book.NodeShape;
import com.mctutor.client.book.QuestText;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestKind;
import com.mctutor.quest.QuestLink;
import com.mctutor.quest.QuestProgress;
import com.mctutor.quest.QuestStatus;
import com.mctutor.quest.SubTask;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * The right-hand page of a lesson: the card of the selected quest (big icon, title, status, the
 * lesson goal, the description as paragraphs, checklist, recipe and the quests it is linked to,
 * each a click away), or the lesson's overview when no quest is selected.
 */
final class QuestCard
{
    /** What the card's clickable lines do. */
    interface Nav
    {
        void open(String questId);

        void tick(Quest quest, SubTask task);
    }

    private static final int WHITE = 0xFFFFFF;
    private static final int BODY = 0xE6E0D6;
    private static final int MUTED = 0xA8A090;
    private static final int FAINT = 0x7E766C;
    private static final int GOLD = 0xE0B030;
    private static final int LINE = 10;

    /** The first recipe making each item, per recipe manager (a new one arrives after /reload). */
    private static final Map<String, Optional<Recipe<?>>> RECIPES = new HashMap<>();
    private static RecipeManager recipesOf;

    private final Font font;
    private final Hits hits;
    private final QuestGraph graph;
    private final QuestProgress progress;
    private final Function<Quest, QuestStatus> status;
    private final Nav nav;

    QuestCard(Font font, Hits hits, QuestGraph graph, QuestProgress progress, Function<Quest, QuestStatus> status, Nav nav)
    {
        this.font = font;
        this.hits = hits;
        this.graph = graph;
        this.progress = progress;
        this.status = status;
        this.nav = nav;
    }

    /** Draws the card of {@code q} from {@code y}; returns the y below it. */
    int quest(GuiGraphics g, Chapter chapter, Chapter.Section lesson, Set<String> lessonIds, Quest q, boolean milestone,
              int x, int y, int w)
    {
        QuestStatus st = status.apply(q);
        NodeShape shape = NodeShape.of(q, milestone);
        BookDraw.bigNode(g, shape, x + 19, y + 20, 19, BookDraw.statusColor(st), BookDraw.stack(q.icon()));
        int tx = x + 43;
        int tw = w - 43;
        int ty = text(g, Component.literal(q.title()).withStyle(ChatFormatting.BOLD), tx, y + 1, tw, WHITE);
        MutableComponent line = Component.empty()
                .append(Component.literal(BookDraw.statusText(st)).withStyle(s -> s.withColor(BookDraw.statusColor(st) & 0xFFFFFF)))
                .append(Component.literal(" · " + BookDraw.roleText(q.role()) + (milestone ? ", milestone" : ""))
                        .withStyle(s -> s.withColor(MUTED)));
        ty = text(g, line, tx, ty + 1, tw, WHITE);
        y = Math.max(y + 42, ty + 2);
        y = text(g, Component.literal(BookDraw.goal(q)), x, y, w, 0xD8D0C0);

        if (!lesson.goal().isBlank())
        {
            y = block(g, "Lesson goal", lesson.goal(), GOLD, x, y + 5, w);
        }
        for (QuestText.Paragraph p : QuestText.paragraphs(q.description()))
        {
            y += 4;
            if (p.kind() == QuestText.Kind.TEXT)
            {
                y = text(g, Component.literal(p.body()), x, y, w, BODY);
                continue;
            }
            int label = switch (p.kind())
            {
                case HOW -> 0x82B4FF;
                case GUIDE -> 0xD8B070;
                default -> GOLD;
            };
            int body = switch (p.kind())
            {
                case HOW -> 0xC8DCFF;
                case GUIDE -> 0xE0D8BC;
                default -> 0xEADCA8;
            };
            y = text(g, Component.empty()
                    .append(Component.literal(p.kind().label + ": ").withStyle(s -> s.withBold(true).withColor(label)))
                    .append(Component.literal(p.body()).withStyle(s -> s.withColor(body))), x, y, w, WHITE);
        }
        if (q.kind() == QuestKind.COMPLETE_QUEST)
        {
            // A main path quest: a click opens the mod lesson it comes from.
            y = heading(g, "From the lesson", x, y + 6);
            y = entry(g, q.target().id(), where(q.target().id(), chapter, lessonIds), x, y, w);
        }
        if (q.kind() == QuestKind.CHECKLIST && !q.tasks().isEmpty())
        {
            y = checklist(g, q, x, y + 6, w);
        }
        if (q.kind().targetsItem())
        {
            y = recipe(g, q.target().id(), x, y + 6, w);
        }
        if (!q.prerequisites().isEmpty())
        {
            y = heading(g, "Needs", x, y + 6);
            for (String pre : q.prerequisites())
            {
                y = entry(g, pre, where(pre, chapter, lessonIds), x, y, w);
            }
        }
        List<String> unlocks = new ArrayList<>();
        for (Chapter c : graph.chapters())
        {
            c.quests().stream().filter(o -> o.prerequisites().contains(q.id())).forEach(o -> unlocks.add(o.id()));
        }
        if (!unlocks.isEmpty())
        {
            y = heading(g, "Unlocks", x, y + 6);
            for (String next : unlocks)
            {
                y = entry(g, next, where(next, chapter, lessonIds), x, y, w);
            }
        }
        List<QuestLink> into = graph.linksInto(q.id());
        if (!into.isEmpty())
        {
            y = heading(g, "Recommended first, from other mods", x, y + 6);
            for (QuestLink link : into)
            {
                y = entry(g, link.needs(), where(link.needs(), chapter, lessonIds), x, y, w);
                if (!link.reason().isBlank())
                {
                    y = text(g, Component.literal(link.reason()), x + 22, y, w - 22, FAINT);
                }
            }
        }
        List<QuestLink> out = graph.linksOutOf(q.id());
        if (!out.isEmpty())
        {
            y = heading(g, "Used by other mods", x, y + 6);
            for (QuestLink link : out)
            {
                y = entry(g, link.quest(), where(link.quest(), chapter, lessonIds), x, y, w);
            }
        }
        if (!q.sources().isEmpty())
        {
            y = text(g, Component.literal("Sources: " + String.join(", ", q.sources())), x, y + 6, w, FAINT);
        }
        return y;
    }

    /** Draws the overview of a lesson (no quest selected); returns the y below it. */
    int lesson(GuiGraphics g, Chapter chapter, Chapter.Section lesson, int index, int count, BookIndex.LessonProgress lp,
               Optional<Quest> milestone, int x, int y, int w)
    {
        y = text(g, Component.literal(chapter.title() + " · lesson " + (index + 1) + " of " + count), x, y, w, MUTED);
        y = text(g, Component.literal(lesson.name()).withStyle(ChatFormatting.BOLD), x, y + 2, w, WHITE);
        BookDraw.bar(g, x, y + 2, Math.min(w, 120), 4, lp.fraction(), lp.complete() ? BookDraw.DONE : BookDraw.AVAILABLE);
        y = text(g, Component.literal(lp.done() + " of " + lp.total() + " quests done"), x, y + 8, w, MUTED);
        if (!lesson.goal().isBlank())
        {
            y = block(g, "Goal", lesson.goal(), GOLD, x, y + 5, w);
        }
        if (!lesson.intro().isBlank())
        {
            y = block(g, lesson.goal().isBlank() ? "About" : "Concept", lesson.intro(), 0x82B4FF, x, y + 5, w);
        }
        else if (!chapter.summary().isBlank())
        {
            y = text(g, Component.literal(chapter.summary()), x, y + 5, w, 0xC8C0B0);
        }
        if (milestone.isPresent())
        {
            y = heading(g, "Milestone", x, y + 6);
            y = entry(g, milestone.get().id(), "", x, y, w);
        }
        return text(g, Component.literal("Click a quest on the path for its card."), x, y + 8, w, FAINT);
    }

    /** Where a linked quest is, seen from this lesson: nothing in the lesson, else its lesson or its chapter. */
    private String where(String questId, Chapter chapter, Set<String> lessonIds)
    {
        if (lessonIds.contains(questId))
        {
            return "";
        }
        Optional<BookIndex.Location> location = BookIndex.locate(graph, questId);
        if (location.isEmpty())
        {
            return "";
        }
        if (location.get().chapterId().equals(chapter.modId()))
        {
            return "(lesson: " + BookIndex.lesson(chapter, location.get().lesson()).name() + ")";
        }
        return "(" + graph.chapter(location.get().chapterId()).map(Chapter::title).orElse(location.get().chapterId()) + ")";
    }

    private int checklist(GuiGraphics g, Quest q, int x, int y, int w)
    {
        boolean questDone = progress.isDone(q.id());
        long done = q.tasks().stream().filter(t -> questDone || progress.isTaskDone(q.id(), t.id())).count();
        y = heading(g, "Checklist " + done + "/" + q.tasks().size(), x, y);
        for (SubTask task : q.tasks())
        {
            boolean ok = questDone || progress.isTaskDone(q.id(), task.id());
            boolean byHand = !ok && task.kind() == QuestKind.READ;
            String label = task.kind() == QuestKind.READ ? "Read: " + BookDraw.name(task.target().id()) : BookDraw.goal(task.kind(), task.target(), 0);
            List<FormattedCharSequence> lines = font.split(Component.literal(label), w - 22);
            int h = Math.max(LINE, lines.size() * LINE);
            if (byHand && hits.hover(x, y, x + w, y + h))
            {
                g.fill(x - 2, y - 1, x + w, y + h, 0x22FFFFFF);
            }
            BookDraw.tick(g, x, y, ok);
            Optional<ItemStack> icon = BookDraw.item(task.target().with().isEmpty() ? task.target().id() : task.target().with());
            if (icon.isPresent())
            {
                BookDraw.item(g, icon.get(), x + 11, y + 1, 0.5f);
            }
            int ly = y + 1;
            for (FormattedCharSequence l : lines)
            {
                g.drawString(font, l, x + 22, ly, ok ? 0x8FD49A : BODY, false);
                ly += LINE;
            }
            if (byHand)
            {
                hits.add(x, y, x + w, y + h, () -> nav.tick(q, task), () -> List.of(Component.literal("Click to tick off")));
            }
            y += h + 1;
        }
        return y;
    }

    /** A line to another quest: tick, icon, title and where it is; clicking opens it. */
    private int entry(GuiGraphics g, String questId, String note, int x, int y, int w)
    {
        Optional<Quest> other = graph.quest(questId);
        String title = other.map(Quest::title).orElse(questId);
        int color = other.map(o -> switch (status.apply(o))
        {
            case DONE -> 0x8FD49A;
            case AVAILABLE -> WHITE;
            case LOCKED -> 0xB0A898;
        }).orElse(FAINT);
        MutableComponent text = Component.literal(title);
        if (!note.isEmpty())
        {
            text.append(Component.literal(" " + note).withStyle(s -> s.withColor(FAINT)));
        }
        List<FormattedCharSequence> lines = font.split(text, w - 22);
        int h = Math.max(LINE, lines.size() * LINE);
        if (other.isPresent() && hits.hover(x, y, x + w, y + h))
        {
            g.fill(x - 2, y - 1, x + w, y + h, 0x22FFFFFF);
        }
        BookDraw.tick(g, x, y, progress.isDone(questId));
        BookDraw.item(g, BookDraw.stack(other.map(Quest::icon).orElse("")), x + 11, y + 1, 0.5f);
        int ly = y + 1;
        for (FormattedCharSequence l : lines)
        {
            g.drawString(font, l, x + 22, ly, color, false);
            ly += LINE;
        }
        if (other.isPresent())
        {
            hits.add(x, y, x + w, y + h, () -> nav.open(questId), () -> List.of(Component.literal("Open " + title)));
        }
        return y + h + 1;
    }

    private int heading(GuiGraphics g, String text, int x, int y)
    {
        g.drawString(font, Component.literal(text).withStyle(ChatFormatting.BOLD), x, y, 0xD8C8A8, false);
        return y + LINE + 1;
    }

    /** A titled paragraph with a coloured bar on its left. */
    private int block(GuiGraphics g, String title, String body, int color, int x, int y, int w)
    {
        List<FormattedCharSequence> head = font.split(Component.literal(title).withStyle(ChatFormatting.BOLD), w - 7);
        List<FormattedCharSequence> lines = font.split(Component.literal(body), w - 7);
        int h = (head.size() + lines.size()) * LINE + 4;
        g.fill(x, y, x + w, y + h, 0x16FFFFFF);
        g.fill(x, y, x + 2, y + h, 0xFF000000 | color);
        int ly = y + 2;
        for (FormattedCharSequence l : head)
        {
            g.drawString(font, l, x + 6, ly, color, false);
            ly += LINE;
        }
        for (FormattedCharSequence l : lines)
        {
            g.drawString(font, l, x + 6, ly, 0xE8E0C8, false);
            ly += LINE;
        }
        return y + h;
    }

    private int text(GuiGraphics g, Component text, int x, int y, int w, int color)
    {
        for (FormattedCharSequence l : font.split(text, Math.max(10, w)))
        {
            g.drawString(font, l, x, y, color, false);
            y += LINE;
        }
        return y;
    }

    private static Optional<Recipe<?>> recipeFor(Minecraft mc, ItemStack result)
    {
        RecipeManager manager = mc.level.getRecipeManager();
        if (manager != recipesOf)
        {
            RECIPES.clear();
            recipesOf = manager;
        }
        String key = String.valueOf(ForgeRegistries.ITEMS.getKey(result.getItem()));
        return RECIPES.computeIfAbsent(key, k ->
        {
            for (Recipe<?> recipe : manager.getRecipes())
            {
                ItemStack out = recipe.getResultItem(mc.level.registryAccess());
                if (!out.isEmpty() && out.getItem() == result.getItem())
                {
                    return Optional.of(recipe);
                }
            }
            return Optional.empty();
        });
    }

    /** The first recipe that makes the item, as an ingredient grid and its output; returns the next free y. */
    private int recipe(GuiGraphics g, String itemId, int x, int y, int w)
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null)
        {
            return y;
        }
        ItemStack result = BookDraw.stack(itemId);
        Optional<Recipe<?>> found = recipeFor(mc, result);
        if (found.isEmpty())
        {
            return text(g, Component.literal("No recipe: find, mine, loot or trade for it."), x, y, w, 0x909090);
        }
        Recipe<?> recipe = found.get();
        ResourceLocation type = ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType());
        y = heading(g, "Recipe", x, y);
        g.drawString(font, type == null ? "recipe" : type.toString(), x, y, 0x909090, false);
        y += 11;
        List<Ingredient> ingredients = recipe.getIngredients();
        int columns = ingredients.size() <= 4 ? 2 : 3;
        long tick = mc.level.getGameTime() / 20;
        for (int i = 0; i < ingredients.size() && i < 9; i++)
        {
            int cx = x + (i % columns) * 18;
            int cy = y + (i / columns) * 18;
            g.fill(cx, cy, cx + 17, cy + 17, 0xFF2A2724);
            ItemStack[] options = ingredients.get(i).getItems();
            if (options.length > 0)
            {
                g.renderItem(options[(int) (tick % options.length)], cx, cy);
            }
        }
        int rows = (Math.min(9, ingredients.size()) + columns - 1) / columns;
        int arrowX = x + columns * 18 + 6;
        int midY = y + Math.max(0, rows * 18 / 2 - 8);
        g.drawString(font, "->", arrowX, midY + 4, WHITE, false);
        ItemStack out = recipe.getResultItem(mc.level.registryAccess());
        g.fill(arrowX + 16, midY, arrowX + 33, midY + 17, 0xFF2A2724);
        g.renderItem(out, arrowX + 16, midY);
        g.renderItemDecorations(font, out, arrowX + 16, midY);
        return y + Math.max(rows, 1) * 18 + 2;
    }
}
