package com.mctutor.client.screen;

import com.mctutor.client.quest.JeiBridge;
import com.mctutor.client.quest.QuestClient;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.ModEdge;
import com.mctutor.quest.PrerequisiteGraph;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestKind;
import com.mctutor.quest.QuestProgress;
import com.mctutor.quest.QuestStatus;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The quest book. The pack map shows one node per mod chapter with links between mods; clicking
 * a mod opens its chapter, laid out in columns by prerequisite depth; clicking a quest opens the
 * detail panel with its description, recipe, prerequisites, sources and actions. Drag to pan,
 * scroll to zoom, like the advancements screen.
 */
public class QuestScreen extends Screen
{
    private static final int PANEL_WIDTH = 170;
    private static final int TOP = 26;
    private static final int MAP_DX = 90;
    private static final int MAP_DY = 64;
    private static final int QUEST_DX = 64;
    private static final int QUEST_DY = 40;
    private static final int NODE = 24;

    private static final int DONE = 0xFF3FA34D;
    private static final int AVAILABLE = 0xFFE0B030;
    private static final int LOCKED = 0xFF4A4A4A;
    private static final int DIMMED = 0x80202020;

    private final Screen parent;
    private EditBox search;
    private Button availableToggle;
    private Button back;
    private final List<Button> detailButtons = new ArrayList<>();

    private final List<Button> sectionButtons = new ArrayList<>();
    private boolean availableOnly;
    private String chapterId;
    private int sectionIndex;
    private String selectedQuest;
    private double panX;
    /** How far the detail panel's text is scrolled up, and how tall it was when last drawn. */
    private int panelScroll;
    private int panelContent;
    private double panY;
    private double zoom = 1.0;
    private boolean dragging;
    private int seenRevision = -1;

    public QuestScreen(Screen parent)
    {
        super(Component.literal("MCTutor quests"));
        this.parent = parent;
    }

    @Override
    protected void init()
    {
        search = new EditBox(font, 8, 4, 140, 16, Component.literal("Search"));
        search.setHint(Component.literal("Search quests"));
        search.setResponder(text -> rebuildDetailButtons());
        addRenderableWidget(search);
        availableToggle = addRenderableWidget(Button.builder(toggleLabel(), b ->
        {
            availableOnly = !availableOnly;
            b.setMessage(toggleLabel());
        }).bounds(154, 3, 96, 18).build());
        back = addRenderableWidget(Button.builder(Component.literal("< Pack map"), b -> openMap())
                .bounds(256, 3, 76, 18).build());
        back.visible = chapterId != null;
        rebuildDetailButtons();
    }

    private Component toggleLabel()
    {
        return Component.literal(availableOnly ? "Available now: on" : "Available now: off");
    }

    private void openMap()
    {
        chapterId = null;
        selectedQuest = null;
        resetView();
        back.visible = false;
        rebuildDetailButtons();
    }

    private void openChapter(String modId)
    {
        chapterId = modId;
        sectionIndex = 0;
        selectedQuest = null;
        resetView();
        back.visible = true;
        rebuildDetailButtons();
    }

    /** Opens the chapter and section holding {@code questId} and selects it (from a link node). */
    private void openQuest(String questId)
    {
        Optional<Chapter> chapter = QuestClient.graph().flatMap(g -> g.chapterOf(questId));
        if (chapter.isEmpty())
        {
            return;
        }
        chapterId = chapter.get().modId();
        List<Chapter.Section> views = chapter.get().views();
        sectionIndex = 0;
        for (int i = 0; i < views.size(); i++)
        {
            if (views.get(i).quests().contains(questId))
            {
                sectionIndex = i;
            }
        }
        selectedQuest = questId;
        resetView();
        back.visible = true;
        rebuildDetailButtons();
    }

    private Optional<Chapter.Section> section(Chapter chapter)
    {
        List<Chapter.Section> views = chapter.views();
        return views.isEmpty() ? Optional.empty() : Optional.of(views.get(Mth.clamp(sectionIndex, 0, views.size() - 1)));
    }

    /** The quests of the open section, in chapter order. */
    private static List<Quest> sectionQuests(Chapter chapter, Chapter.Section section)
    {
        return chapter.quests().stream().filter(q -> section.quests().contains(q.id())).toList();
    }

    /** A faded node for a quest outside the open section that one of its quests needs. */
    private record External(String questId, String icon, int x, int y, boolean otherMod, String label)
    {
    }

    private void rebuildSectionButtons()
    {
        sectionButtons.forEach(this::removeWidget);
        sectionButtons.clear();
        Optional<Chapter> chapter = chapterId == null ? Optional.empty() : QuestClient.graph().flatMap(g -> g.chapter(chapterId));
        if (chapter.isEmpty() || chapter.get().views().size() < 2)
        {
            return;
        }
        int count = chapter.get().views().size();
        sectionButtons.add(addRenderableWidget(Button.builder(Component.literal("<"), b ->
        {
            sectionIndex = (sectionIndex + count - 1) % count;
            selectedQuest = null;
            resetView();
            rebuildDetailButtons();
        }).bounds(8, TOP + 2, 16, 16).build()));
        sectionButtons.add(addRenderableWidget(Button.builder(Component.literal(">"), b ->
        {
            sectionIndex = (sectionIndex + 1) % count;
            selectedQuest = null;
            resetView();
            rebuildDetailButtons();
        }).bounds(28, TOP + 2, 16, 16).build()));
    }

    private void resetView()
    {
        panX = 0;
        panY = 0;
        zoom = 1.0;
    }

    private int canvasRight()
    {
        return selectedQuest != null || chapterId != null ? width - PANEL_WIDTH : width;
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick)
    {
        if (seenRevision != QuestClient.revision())
        {
            seenRevision = QuestClient.revision();
            rebuildDetailButtons();
        }
        renderBackground(g);
        Optional<QuestGraph> graph = QuestClient.graph();
        if (graph.isEmpty())
        {
            g.drawCenteredString(font, QuestClient.building() ? "Building the tutorial for this modpack..."
                    : "No tutorial yet. Join a world, or run /aitutor quests rebuild.", width / 2, height / 2, 0xFFFFFF);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }
        QuestProgress progress = QuestClient.progress();
        g.enableScissor(0, TOP, canvasRight(), height);
        g.pose().pushPose();
        g.pose().translate(canvasRight() / 2.0 + panX, TOP + 30 + panY, 0);
        g.pose().scale((float) zoom, (float) zoom, 1);
        Object hovered;
        double wx = (mouseX - canvasRight() / 2.0 - panX) / zoom;
        double wy = (mouseY - TOP - 30 - panY) / zoom;
        boolean inCanvas = mouseX < canvasRight() && mouseY > TOP;
        if (chapterId == null)
        {
            hovered = renderMap(g, graph.get(), progress, inCanvas ? wx : Double.NaN, wy);
        }
        else
        {
            Optional<Chapter> chapter = graph.get().chapter(chapterId);
            hovered = chapter.isPresent() ? renderChapter(g, graph.get(), chapter.get(), progress, inCanvas ? wx : Double.NaN, wy)
                    : null;
        }
        g.pose().popPose();
        g.disableScissor();

        String header = chapterId == null ? graph.get().chapters().size() + " mods, " + progress.doneIn(graph.get()) + "/"
                + graph.get().questCount() + " quests done"
                : graph.get().chapter(chapterId).map(c -> c.title() + "  " + Math.round(100 * progress.fractionDone(c)) + "%").orElse("");
        g.drawString(font, header, 340, 8, 0xFFFFFF);
        graph.get().chapter(chapterId == null ? "" : chapterId).filter(c -> c.views().size() > 1).ifPresent(c ->
        {
            Chapter.Section s = section(c).orElseThrow();
            g.drawString(font, s.name() + " (" + (Mth.clamp(sectionIndex, 0, c.views().size() - 1) + 1) + "/"
                    + c.views().size() + ")", 50, TOP + 6, 0xFFFFFF);
        });
        if (QuestClient.building())
        {
            g.drawString(font, "(updating...)", 340, 18, 0xA0A0A0);
        }
        renderPanel(g, graph.get(), progress);
        super.render(g, mouseX, mouseY, partialTick);
        if (hovered instanceof Chapter c)
        {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(c.title()));
            lines.add(Component.literal(Math.round(100 * progress.fractionDone(c)) + "% of " + c.quests().size() + " quests"));
            for (ModEdge e : graph.get().modEdges())
            {
                if (e.touches(c.modId()))
                {
                    lines.add(Component.literal(e.reason()).withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            }
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
        else if (hovered instanceof External e)
        {
            g.renderComponentTooltip(font, List.of(Component.literal(e.label()),
                    Component.literal(e.otherMod() ? "Recommended first, from another mod (click to open)"
                            : "Needed first, in another section (click to open)").withStyle(net.minecraft.ChatFormatting.GRAY)),
                    mouseX, mouseY);
        }
        else if (hovered instanceof Quest q)
        {
            g.renderComponentTooltip(font, List.of(Component.literal(q.title()),
                    Component.literal(statusText(progress.status(q, graph.get()))).withStyle(net.minecraft.ChatFormatting.GRAY)), mouseX, mouseY);
        }
    }

    private Object renderMap(GuiGraphics g, QuestGraph graph, QuestProgress progress, double wx, double wy)
    {
        Map<String, int[]> centers = new HashMap<>();
        for (Chapter c : graph.chapters())
        {
            centers.put(c.modId(), new int[]{c.position().x() * MAP_DX, c.position().y() * MAP_DY});
        }
        for (ModEdge e : graph.modEdges())
        {
            int[] a = centers.get(e.from());
            int[] b = centers.get(e.to());
            if (a != null && b != null)
            {
                int color = switch (e.kind())
                {
                    case ADDON_OF -> 0xFFD8B040;
                    case REQUIRES -> 0xFF6090E0;
                    case SHARES_MATERIALS -> 0xFF808080;
                };
                line(g, a[0], a[1], b[0], b[1], 1 + (int) Math.round(e.weight() * 3), color);
            }
        }
        Object hovered = null;
        for (Chapter c : graph.chapters())
        {
            int[] p = centers.get(c.modId());
            double fraction = progress.fractionDone(c);
            boolean anyAvailable = c.quests().stream().anyMatch(q -> progress.status(q, graph) == QuestStatus.AVAILABLE);
            int color = fraction >= 1 ? DONE : anyAvailable ? AVAILABLE : LOCKED;
            boolean visible = matches(c) && (!availableOnly || anyAvailable);
            node(g, p[0], p[1], color, c.icon(), visible);
            ring(g, p[0], p[1], NODE / 2 + 4, fraction);
            String title = font.plainSubstrByWidth(c.title(), MAP_DX - 6);
            g.drawCenteredString(font, title, p[0], p[1] + NODE / 2 + 7, visible ? 0xFFFFFF : 0x707070);
            if (Math.abs(wx - p[0]) <= NODE / 2.0 && Math.abs(wy - p[1]) <= NODE / 2.0)
            {
                hovered = c;
            }
        }
        return hovered;
    }

    /** Layered layout of one section: columns by prerequisite depth within the section. */
    private static Map<String, int[]> questPositions(List<Quest> quests)
    {
        Map<String, Integer> depth = PrerequisiteGraph.depths(quests);
        Map<Integer, Integer> rows = new HashMap<>();
        Map<String, int[]> out = new HashMap<>();
        int maxDepth = depth.values().stream().max(Integer::compare).orElse(0);
        for (Quest q : quests)
        {
            int d = Math.max(0, depth.getOrDefault(q.id(), 0));
            int row = rows.merge(d, 1, Integer::sum) - 1;
            out.put(q.id(), new int[]{(d - maxDepth / 2) * QUEST_DX, row * QUEST_DY});
        }
        return out;
    }

    /**
     * Quests outside the section that its quests need: prerequisites in other sections of the
     * chapter, and quests of other mods linked to them. Drawn faded in a column left of the
     * section, one node per needed quest.
     */
    private static List<External> externals(QuestGraph graph, List<Quest> quests, Map<String, int[]> pos)
    {
        int minX = pos.values().stream().mapToInt(p -> p[0]).min().orElse(0);
        Map<String, External> out = new java.util.LinkedHashMap<>();
        for (Quest q : quests)
        {
            List<String> needs = new ArrayList<>();
            q.prerequisites().stream().filter(p -> !pos.containsKey(p)).forEach(needs::add);
            graph.linksInto(q.id()).forEach(l -> needs.add(l.needs()));
            for (String id : needs)
            {
                if (out.containsKey(id))
                {
                    continue;
                }
                Optional<Quest> other = graph.quest(id);
                Optional<Chapter> owner = graph.chapterOf(id);
                if (other.isPresent() && owner.isPresent())
                {
                    boolean otherMod = !owner.get().modId().equals(com.mctutor.quest.QuestLink.modOf(q.id()));
                    out.put(id, new External(id, other.get().icon(), minX - QUEST_DX, out.size() * QUEST_DY, otherMod,
                            other.get().title() + (otherMod ? " (" + owner.get().title() + ")" : "")));
                }
            }
        }
        return new ArrayList<>(out.values());
    }

    private Object renderChapter(GuiGraphics g, QuestGraph graph, Chapter chapter, QuestProgress progress, double wx, double wy)
    {
        Optional<Chapter.Section> section = section(chapter);
        List<Quest> quests = section.map(s -> sectionQuests(chapter, s)).orElse(chapter.quests());
        Map<String, int[]> pos = questPositions(quests);
        List<External> externals = externals(graph, quests, pos);
        Map<String, External> externalById = new HashMap<>();
        externals.forEach(e -> externalById.put(e.questId(), e));
        for (Quest q : quests)
        {
            int[] b = pos.get(q.id());
            for (String pre : q.prerequisites())
            {
                int[] a = pos.get(pre);
                External e = externalById.get(pre);
                if (a != null)
                {
                    line(g, a[0], a[1], b[0], b[1], 2, progress.isDone(pre) ? DONE : 0xFF606060);
                }
                else if (e != null)
                {
                    line(g, e.x(), e.y(), b[0], b[1], 1, 0xFF505050);
                }
            }
            for (com.mctutor.quest.QuestLink link : graph.linksInto(q.id()))
            {
                External e = externalById.get(link.needs());
                if (e != null)
                {
                    line(g, e.x(), e.y(), b[0], b[1], 1, progress.isDone(link.needs()) ? DONE : 0xFF6090E0);
                }
            }
        }
        Object hovered = null;
        for (External e : externals)
        {
            node(g, e.x(), e.y(), e.otherMod() ? 0xFF6090E0 : 0xFF707070, e.icon(), false);
            if (Math.abs(wx - e.x()) <= NODE / 2.0 && Math.abs(wy - e.y()) <= NODE / 2.0)
            {
                hovered = e;
            }
        }
        for (Quest q : quests)
        {
            int[] p = pos.get(q.id());
            QuestStatus status = progress.status(q, graph);
            int color = switch (status)
            {
                case DONE -> DONE;
                case AVAILABLE -> AVAILABLE;
                case LOCKED -> LOCKED;
            };
            boolean visible = matches(q) && (!availableOnly || status == QuestStatus.AVAILABLE);
            node(g, p[0], p[1], color, q.icon(), visible);
            if (q.id().equals(selectedQuest))
            {
                g.renderOutline(p[0] - NODE / 2 - 2, p[1] - NODE / 2 - 2, NODE + 4, NODE + 4, 0xFFFFFFFF);
            }
            if (Math.abs(wx - p[0]) <= NODE / 2.0 && Math.abs(wy - p[1]) <= NODE / 2.0)
            {
                hovered = q;
            }
        }
        return hovered;
    }

    private void node(GuiGraphics g, int cx, int cy, int color, String icon, boolean visible)
    {
        int h = NODE / 2;
        g.fill(cx - h - 1, cy - h - 1, cx + h + 1, cy + h + 1, 0xFF000000);
        g.fill(cx - h, cy - h, cx + h, cy + h, color);
        g.fill(cx - h + 2, cy - h + 2, cx + h - 2, cy + h - 2, 0xFF1E1E1E);
        g.renderItem(stack(icon), cx - 8, cy - 8);
        if (!visible)
        {
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.fill(cx - h - 1, cy - h - 1, cx + h + 1, cy + h + 1, DIMMED);
            g.pose().popPose();
        }
    }

    /** A progress ring: the done fraction in green, clockwise from the top. */
    private static void ring(GuiGraphics g, int cx, int cy, int radius, double fraction)
    {
        int segments = 32;
        for (int i = 0; i < segments; i++)
        {
            double angle = -Math.PI / 2 + 2 * Math.PI * i / segments;
            int x = cx + (int) Math.round(radius * Math.cos(angle));
            int y = cy + (int) Math.round(radius * Math.sin(angle));
            g.fill(x - 1, y - 1, x + 1, y + 1, i < fraction * segments ? DONE : 0xFF303030);
        }
    }

    private static void line(GuiGraphics g, int x1, int y1, int x2, int y2, int thickness, int color)
    {
        double dx = x2 - x1;
        double dy = y2 - y1;
        int length = (int) Math.round(Math.sqrt(dx * dx + dy * dy));
        g.pose().pushPose();
        g.pose().translate(x1, y1, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        int half = Math.max(1, thickness / 2);
        g.fill(0, -half, length, thickness - half, color);
        g.pose().popPose();
    }

    // ------------------------------------------------------------------ detail panel

    /** Top of the action buttons pinned to the bottom of the detail panel. */
    private int buttonsTop()
    {
        return height - 4 - 22 * detailButtons.size();
    }

    private void renderPanel(GuiGraphics g, QuestGraph graph, QuestProgress progress)
    {
        if (chapterId == null)
        {
            return;
        }
        int x = width - PANEL_WIDTH;
        g.fill(x, TOP, width, height, 0xE0101010);
        g.vLine(x, TOP, height, 0xFF505050);
        int bottom = detailButtons.isEmpty() ? height : buttonsTop() - 2;
        g.enableScissor(x + 1, TOP, width, bottom);
        int top = TOP + 6 - panelScroll;
        int y = top;
        int w = PANEL_WIDTH - 12;
        Optional<Chapter> chapter = graph.chapter(chapterId);
        Optional<Quest> quest = selectedQuest == null ? Optional.empty() : graph.quest(selectedQuest);
        if (quest.isEmpty())
        {
            if (chapter.isPresent())
            {
                y = text(g, Component.literal(chapter.get().title()).withStyle(net.minecraft.ChatFormatting.BOLD), x + 6, y, w, 0xFFFFFF);
                Optional<Chapter.Section> view = section(chapter.get());
                if (chapter.get().views().size() > 1 && view.isPresent())
                {
                    y = text(g, Component.literal(view.get().name()).withStyle(net.minecraft.ChatFormatting.UNDERLINE), x + 6, y + 4,
                            w, 0xE0B030);
                    if (!view.get().intro().isBlank())
                    {
                        y = text(g, Component.literal(view.get().intro()), x + 6, y + 2, w, 0xE0E0E0);
                    }
                }
                y = text(g, Component.literal(chapter.get().summary()), x + 6, y + 4, w, 0xC0C0C0);
                y = text(g, Component.literal("Click a quest for details."), x + 6, y + 6, w, 0x808080);
            }
            finishPanel(g, y, top, bottom);
            return;
        }
        Quest q = quest.get();
        g.renderItem(stack(q.icon()), x + 6, y);
        y = text(g, Component.literal(q.title()).withStyle(net.minecraft.ChatFormatting.BOLD), x + 26, y + 4, w - 20, 0xFFFFFF);
        y = text(g, Component.literal(statusText(progress.status(q, graph)) + " - " + goal(q)), x + 6, y + 4, w, 0xA0A0A0);
        y += 2;
        for (String line : q.description().split("\n"))
        {
            if (line.isBlank())
            {
                continue;
            }
            int color = line.startsWith("How:") ? 0xC8E0FF : line.startsWith("Guide:") ? 0xD8D0B0
                    : line.startsWith("Next:") ? 0xE0B030 : 0xE0E0E0;
            y = text(g, Component.literal(line), x + 6, y + 2, w, color);
        }
        if (q.kind().targetsItem())
        {
            y = recipe(g, q.target().id(), x + 6, y + 6);
        }
        if (!q.prerequisites().isEmpty())
        {
            y = text(g, Component.literal("Needs:"), x + 6, y + 4, w, 0xFFFFFF);
            for (String pre : q.prerequisites())
            {
                String title = graph.quest(pre).map(Quest::title).orElse(pre);
                y = text(g, Component.literal((progress.isDone(pre) ? "[x] " : "[ ] ") + title), x + 10, y, w - 4,
                        progress.isDone(pre) ? 0x7FD08A : 0xC0C0C0);
            }
        }
        List<Quest> unlocks = chapter.map(c -> c.quests().stream().filter(o -> o.prerequisites().contains(q.id())).toList())
                .orElse(List.of());
        if (!unlocks.isEmpty())
        {
            y = text(g, Component.literal("Unlocks:"), x + 6, y + 4, w, 0xFFFFFF);
            for (Quest next : unlocks)
            {
                y = text(g, Component.literal((progress.isDone(next.id()) ? "[x] " : "> ") + next.title()), x + 10, y, w - 4,
                        progress.isDone(next.id()) ? 0x7FD08A : 0xE0B030);
            }
        }
        List<com.mctutor.quest.QuestLink> into = graph.linksInto(q.id());
        if (!into.isEmpty())
        {
            y = text(g, Component.literal("Recommended first:"), x + 6, y + 4, w, 0xFFFFFF);
            for (com.mctutor.quest.QuestLink link : into)
            {
                y = text(g, Component.literal((progress.isDone(link.needs()) ? "[x] " : "[ ] ") + link.reason()), x + 10, y,
                        w - 4, progress.isDone(link.needs()) ? 0x7FD08A : 0x9DB8F0);
            }
        }
        List<com.mctutor.quest.QuestLink> out = graph.linksOutOf(q.id());
        if (!out.isEmpty())
        {
            String users = String.join(", ", out.stream().map(l -> graph.quest(l.quest()).map(Quest::title).orElse(l.quest())
                    + " (" + graph.chapterOf(l.quest()).map(Chapter::title).orElse("") + ")").toList());
            y = text(g, Component.literal("Used by: " + users), x + 6, y + 4, w, 0x9DB8F0);
        }
        if (!q.sources().isEmpty())
        {
            y = text(g, Component.literal("Sources: " + String.join(", ", q.sources())), x + 6, y + 4, w, 0x808080);
        }
        finishPanel(g, y, top, bottom);
    }

    /** Ends the panel's scissor, keeps the scroll in range and draws a scroll bar when the text is taller than the panel. */
    private void finishPanel(GuiGraphics g, int y, int top, int bottom)
    {
        g.disableScissor();
        panelContent = y - top + 6;
        int visible = bottom - TOP;
        panelScroll = Mth.clamp(panelScroll, 0, Math.max(0, panelContent - visible));
        if (panelContent > visible)
        {
            int barHeight = Math.max(12, visible * visible / panelContent);
            int barY = TOP + (visible - barHeight) * panelScroll / Math.max(1, panelContent - visible);
            g.fill(width - 3, barY, width - 1, barY + barHeight, 0xFF808080);
        }
        int buttonY = buttonsTop();
        for (Button button : detailButtons)
        {
            button.setY(buttonY);
            buttonY += 22;
        }
    }

    private int text(GuiGraphics g, Component text, int x, int y, int width, int color)
    {
        for (FormattedCharSequence line : font.split(text, width))
        {
            g.drawString(font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    /** The first recipe that makes the item, as an ingredient grid and its output; returns the next free y. */
    private int recipe(GuiGraphics g, String itemId, int x, int y)
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null)
        {
            return y;
        }
        ItemStack result = stack(itemId);
        Recipe<?> found = null;
        for (Recipe<?> recipe : mc.level.getRecipeManager().getRecipes())
        {
            ItemStack out = recipe.getResultItem(mc.level.registryAccess());
            if (!out.isEmpty() && out.getItem() == result.getItem())
            {
                found = recipe;
                break;
            }
        }
        if (found == null)
        {
            return text(g, Component.literal("No recipe: find, mine, loot or trade for it."), x, y, PANEL_WIDTH - 12, 0x909090);
        }
        ResourceLocation type = ForgeRegistries.RECIPE_TYPES.getKey(found.getType());
        g.drawString(font, type == null ? "recipe" : type.toString(), x, y, 0x909090, false);
        y += 11;
        List<Ingredient> ingredients = found.getIngredients();
        int columns = ingredients.size() <= 4 ? 2 : 3;
        long tick = (mc.level.getGameTime() / 20);
        for (int i = 0; i < ingredients.size() && i < 9; i++)
        {
            int cx = x + (i % columns) * 18;
            int cy = y + (i / columns) * 18;
            g.fill(cx, cy, cx + 17, cy + 17, 0xFF2A2A2A);
            ItemStack[] options = ingredients.get(i).getItems();
            if (options.length > 0)
            {
                g.renderItem(options[(int) (tick % options.length)], cx, cy);
            }
        }
        int rows = (Math.min(9, ingredients.size()) + columns - 1) / columns;
        int arrowX = x + columns * 18 + 6;
        int midY = y + Math.max(0, rows * 18 / 2 - 8);
        g.drawString(font, "->", arrowX, midY + 4, 0xFFFFFF, false);
        g.fill(arrowX + 16, midY, arrowX + 33, midY + 17, 0xFF2A2A2A);
        g.renderItem(found.getResultItem(mc.level.registryAccess()), arrowX + 16, midY);
        g.renderItemDecorations(font, found.getResultItem(mc.level.registryAccess()), arrowX + 16, midY);
        return y + Math.max(rows, 1) * 18 + 2;
    }

    private void rebuildDetailButtons()
    {
        rebuildSectionButtons();
        detailButtons.forEach(this::removeWidget);
        detailButtons.clear();
        panelScroll = 0;
        Optional<Quest> quest = selectedQuest == null ? Optional.empty()
                : QuestClient.graph().flatMap(g -> g.quest(selectedQuest));
        if (quest.isEmpty() || chapterId == null)
        {
            return;
        }
        Quest q = quest.get();
        int x = width - PANEL_WIDTH + 6;
        int w = PANEL_WIDTH - 12;
        detailButtons.add(addRenderableWidget(Button.builder(Component.literal("Ask tutor"), b -> askTutor(q))
                .bounds(x, 0, w, 20).build()));
        if (q.kind().targetsItem() && JeiBridge.available())
        {
            detailButtons.add(addRenderableWidget(Button.builder(Component.literal("Show in JEI"),
                    b -> JeiBridge.showRecipes(stack(q.target().id()))).bounds(x, 0, w, 20).build()));
        }
        if (q.kind() == QuestKind.READ)
        {
            boolean done = QuestClient.progress().isDone(q.id());
            detailButtons.add(addRenderableWidget(Button.builder(Component.literal(done ? "Mark not done" : "Mark done"), b ->
            {
                if (QuestClient.progress().isDone(q.id()))
                {
                    QuestClient.reset(q);
                }
                else
                {
                    QuestClient.complete(q);
                }
            }).bounds(x, 0, w, 20).build()));
        }
    }

    private void askTutor(Quest q)
    {
        String mod = QuestClient.graph().flatMap(g -> g.chapterOf(q.id())).map(Chapter::title).orElse("");
        String question = "/aitutor How do I do the quest \"" + q.title() + "\" (" + goal(q) + ") in " + mod + "? "
                + q.description().replace('\n', ' ');
        Minecraft.getInstance().setScreen(new ChatScreen(question.length() > 256 ? question.substring(0, 256) : question));
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button)
    {
        if (super.mouseClicked(mouseX, mouseY, button))
        {
            return true;
        }
        if (button != 0 || mouseX >= canvasRight() || mouseY <= TOP || QuestClient.graph().isEmpty())
        {
            return false;
        }
        double wx = (mouseX - canvasRight() / 2.0 - panX) / zoom;
        double wy = (mouseY - TOP - 30 - panY) / zoom;
        QuestGraph graph = QuestClient.graph().get();
        if (chapterId == null)
        {
            for (Chapter c : graph.chapters())
            {
                if (Math.abs(wx - c.position().x() * MAP_DX) <= NODE / 2.0 && Math.abs(wy - c.position().y() * MAP_DY) <= NODE / 2.0)
                {
                    openChapter(c.modId());
                    return true;
                }
            }
        }
        else
        {
            Optional<Chapter> chapter = graph.chapter(chapterId);
            if (chapter.isPresent())
            {
                Optional<Chapter.Section> section = section(chapter.get());
                List<Quest> quests = section.map(s -> sectionQuests(chapter.get(), s)).orElse(chapter.get().quests());
                Map<String, int[]> pos = questPositions(quests);
                for (External e : externals(graph, quests, pos))
                {
                    if (Math.abs(wx - e.x()) <= NODE / 2.0 && Math.abs(wy - e.y()) <= NODE / 2.0)
                    {
                        openQuest(e.questId());
                        return true;
                    }
                }
                for (Quest q : quests)
                {
                    int[] p = pos.get(q.id());
                    if (Math.abs(wx - p[0]) <= NODE / 2.0 && Math.abs(wy - p[1]) <= NODE / 2.0)
                    {
                        selectedQuest = q.id();
                        rebuildDetailButtons();
                        return true;
                    }
                }
            }
        }
        dragging = true;
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button)
    {
        dragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY)
    {
        if (dragging && button == 0)
        {
            panX += dragX;
            panY += dragY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta)
    {
        if (chapterId != null && mouseX >= width - PANEL_WIDTH && mouseY > TOP)
        {
            // Scroll the detail panel's text, ten pixels a line.
            panelScroll = Math.max(0, panelScroll - (int) Math.round(delta * 20));
            return true;
        }
        if (mouseX < canvasRight() && mouseY > TOP)
        {
            double old = zoom;
            zoom = Mth.clamp(zoom * (delta > 0 ? 1.15 : 1 / 1.15), 0.4, 2.5);
            // Zoom around the cursor.
            double cx = mouseX - canvasRight() / 2.0;
            double cy = mouseY - TOP - 30;
            panX = cx - (cx - panX) * zoom / old;
            panY = cy - (cy - panY) * zoom / old;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers)
    {
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE && !search.isFocused() && chapterId != null)
        {
            openMap();
            return true;
        }
        if (!search.isFocused() && com.mctutor.client.ClientKeys.OPEN_QUESTS.matches(key, scanCode))
        {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose()
    {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean isPauseScreen()
    {
        return false;
    }

    // ------------------------------------------------------------------ helpers

    private boolean matches(Chapter c)
    {
        String query = query();
        return query.isEmpty() || c.title().toLowerCase(Locale.ROOT).contains(query) || c.modId().contains(query)
                || c.quests().stream().anyMatch(this::matches);
    }

    private boolean matches(Quest q)
    {
        String query = query();
        return query.isEmpty() || q.title().toLowerCase(Locale.ROOT).contains(query)
                || q.target().id().contains(query) || q.description().toLowerCase(Locale.ROOT).contains(query);
    }

    private String query()
    {
        return search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
    }

    private static String statusText(QuestStatus status)
    {
        return switch (status)
        {
            case DONE -> "Done";
            case AVAILABLE -> "Available";
            case LOCKED -> "Locked";
        };
    }

    static String goal(Quest q)
    {
        String target = q.target().id();
        return switch (q.kind())
        {
            case OBTAIN_ITEM -> "have " + q.target().count() + "x " + target;
            case CRAFT_ITEM -> "craft " + target;
            case VISIT_DIMENSION -> "enter " + target;
            case ADVANCEMENT -> "advancement " + target;
            case USE_BLOCK -> "use " + target;
            case KILL_ENTITY -> "defeat " + target;
            case READ -> "read";
            case PLACE_BLOCK -> "place " + target;
            case BUILD -> "build around " + target;
            case INTERACT -> q.target().with().isEmpty() ? "open " + target : "use " + q.target().with() + " on " + target;
            case CHECKLIST -> q.tasks().size() + " tasks";
        };
    }

    static ItemStack stack(String itemId)
    {
        ResourceLocation id = ResourceLocation.tryParse(itemId == null ? "" : itemId);
        var item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        return item == null || item == Items.AIR ? new ItemStack(Items.BOOK) : new ItemStack(item);
    }
}
