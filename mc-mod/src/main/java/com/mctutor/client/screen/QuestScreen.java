package com.mctutor.client.screen;

import com.mctutor.client.ClientKeys;
import com.mctutor.client.ClientSettings;
import com.mctutor.client.book.Anim;
import com.mctutor.client.book.BookIndex;
import com.mctutor.client.book.BookState;
import com.mctutor.client.book.Clicks;
import com.mctutor.client.book.ContinueRule;
import com.mctutor.client.book.Glow;
import com.mctutor.client.book.HoverSound;
import com.mctutor.client.book.KeyNav;
import com.mctutor.client.book.LessonDone;
import com.mctutor.client.book.LessonPath;
import com.mctutor.client.book.Motion;
import com.mctutor.client.book.NodeShape;
import com.mctutor.client.book.Scroll;
import com.mctutor.client.book.TextWrap;
import com.mctutor.client.book.Unlocks;
import com.mctutor.client.quest.JeiBridge;
import com.mctutor.client.quest.QuestClient;
import com.mctutor.client.quest.QuestFeedback;
import com.mctutor.client.quest.QuestSounds;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.ProgressEvaluator;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestKind;
import com.mctutor.quest.QuestProgress;
import com.mctutor.quest.QuestRole;
import com.mctutor.quest.QuestStatus;
import com.mctutor.quest.SubTask;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The quest book: a bound book with the chapters on the left page (a "Main path" group when the
 * graph has the main path chapter, then "Mods") and one of three pages on the right: a chapter's
 * lessons with their progress, a lesson's quests as a path beside the selected quest's card, or
 * the pack map. "Continue" opens the next available quest; the book reopens where it was left in
 * this world ({@link BookMemory}), and can pin the next quest to the HUD ({@link QuestHud}).
 * Pages turn with a sound, nodes grow under the mouse, the selected quest pulses, the card slides
 * in, quests unlocked since the last opening flash once, and a finished lesson shows a summary
 * panel. Panels scroll with inertia; arrow keys, Tab, Enter and Backspace work the book.
 */
public class QuestScreen extends Screen implements QuestCard.Nav
{
    private static final int ROW_H = 34;
    private static final int NODE_R = 12;
    private static final int STAR_R = 14;
    private static final int LANE_GAP = 5;
    private static final int LESSON_ROW = 32;
    private static final int SIDE_ROW = 22;
    private static final int MAX_BADGES = 3;
    /** One wheel notch scrolls this far once the coast is over. */
    private static final int WHEEL_STEP = 28;
    private static final long CARD_SLIDE_MILLIS = 220;
    private static final int CARD_SLIDE_PX = 28;
    private static final long PULSE_MILLIS = 1400;
    private static final long FLASH_MILLIS = 1400;
    private static final long PANEL_MILLIS = 300;
    /** Sidebar buttons under the chapter list: Sounds and Pack map. */
    private static final int SIDE_BUTTONS = 37;

    private static final int COVER = 0xFF5C3A1E;
    private static final int COVER_EDGE = 0xFF2A1A0C;
    private static final int COVER_LIGHT = 0xFF8A5A30;
    private static final int PAGE = 0xF2201D1A;
    private static final int SIDE_PAGE = 0xF2282420;
    private static final int CARD = 0xF22B2723;
    private static final int RULE = 0xFF4A3F33;
    private static final int WHITE = 0xFFFFFF;
    private static final int MUTED = 0xA8A090;
    private static final int FAINT = 0x7E766C;
    private static final int HEADING = 0xC8A878;

    private final Screen parent;
    private final Hits hits = new Hits();
    private final PackMapView map = new PackMapView();
    /** Quest statuses and wrapped titles of the current graph and progress revision. */
    private final Map<String, QuestStatus> statuses = new HashMap<>();
    private final Map<String, List<String>> titles = new HashMap<>();
    /** Whether each quest matches {@link #matchedQuery}. */
    private final Map<String, Boolean> matched = new HashMap<>();
    private String matchedQuery = "";
    private final List<Button> cardButtons = new ArrayList<>();
    private EditBox search;

    private BookState.Page page = BookState.Page.CHAPTER;
    private BookState.Page beforeMap = BookState.Page.CHAPTER;
    private String chapterId;
    private int lessonIndex;
    private String selectedQuest;
    private boolean availableOnly;
    private String searchText = "";
    private final Scroll sideScroll = new Scroll();
    private final Scroll pageScroll = new Scroll();
    private final Scroll pathScroll = new Scroll();
    private final Scroll cardScroll = new Scroll();
    /** The time of this frame and the milliseconds since the last one. */
    private long now;
    private double frameDt;
    private long lastFrame = -1;
    private boolean opened;
    private final HoverSound hoverSound = new HoverSound();
    /** Hover growth of nodes ({@link Glow#toward}) and the one-time flash of new quests ({@link Glow#once}). */
    private final Glow glow = new Glow(40, FLASH_MILLIS);
    private final Clicks clicks = new Clicks();
    /** Quests unlocked since the book was last open ({@code null} until the graph is there), and those flashed so far. */
    private Set<String> fresh;
    private final Set<String> flashed = new HashSet<>();
    /** The quest the card shows and when it slid in. */
    private String cardFor;
    private Anim cardAnim = Anim.DONE;
    /** The lesson summary panel on top of the book, and when it opened. */
    private Summary summary;
    private Anim summaryAnim = Anim.DONE;
    /** The lesson row the arrow keys point at on a chapter page, -1 for none; row tops in the page's content. */
    private int lessonFocus = -1;
    private final List<Integer> lessonRowTops = new ArrayList<>();
    /** Heights of the scrolled contents when last drawn. */
    private int sideContent;
    private int pageContent;
    private int pathContent;
    private int cardContent;
    private boolean restored;
    private int seenRevision = -1;
    private String flash = "";
    private long flashUntil;

    // Layout, recomputed on every init: the frame, the left page (sidebar), the right page and its parts.
    private int fx0;
    private int fy0;
    private int fx1;
    private int fy1;
    private int sx0;
    private int sx1;
    private int cx0;
    private int cx1;
    private int topY;
    private int bodyTop;
    private int pageTop;
    private int bottom;
    private int cardX0;
    private int pathX1;
    private int topButtonsX;
    private int cardButtonsTop;

    public QuestScreen(Screen parent)
    {
        super(Component.literal("MCTutor quest book"));
        this.parent = parent;
    }

    private void layout()
    {
        fx0 = 4;
        fy0 = 4;
        fx1 = width - 4;
        fy1 = height - 4;
        int ix0 = fx0 + 6;
        int ix1 = fx1 - 6;
        topY = fy0 + 6;
        bottom = fy1 - 6;
        int sideW = Mth.clamp((ix1 - ix0) / 4, 76, 120);
        sx0 = ix0;
        sx1 = ix0 + sideW;
        cx0 = sx1 + 8;
        cx1 = ix1;
        bodyTop = topY + 22;
        pageTop = bodyTop + 20;
        int cardW = Mth.clamp((cx1 - cx0) * 9 / 20, 130, 220);
        cardX0 = cx1 - cardW;
        pathX1 = cardX0 - 4;
    }

    @Override
    protected void init()
    {
        layout();
        titles.clear();
        if (!restored)
        {
            restore();
        }
        if (!opened)
        {
            opened = true;
            QuestSounds.pageTurn();
        }
        search = new EditBox(font, sx0 + 1, topY + 1, sx1 - sx0 - 2, 16, Component.literal("Search"));
        search.setHint(Component.literal("Search quests"));
        search.setValue(searchText);
        search.setResponder(text -> searchText = text);
        addRenderableWidget(search);

        int x = cx1;
        x = topButton(x, 54, "Continue", b -> continueQuest(),
                "Open the next available quest: the first of this chapter in lesson order, else of the other chapters");
        x = topButton(x, 52, BookMemory.hud() ? "Pin: on" : "Pin: off", b ->
        {
            BookMemory.toggleHud();
            rebuildWidgets();
        }, "Show the next quest (where Continue goes) on the game screen. Key: " + objectiveKey());
        x = topButton(x, 78, availableOnly ? "Available: on" : "Available: off", b ->
        {
            availableOnly = !availableOnly;
            rebuildWidgets();
        }, "Fade every quest that is not available now");
        topButtonsX = x;
        addRenderableWidget(Button.builder(Component.literal("Pack map"), b -> openMap()).bounds(sx0, bottom - 16, sx1 - sx0, 16)
                .tooltip(Tooltip.create(Component.literal("Every mod of the pack and the links between them"))).build());
        addRenderableWidget(Button.builder(Component.literal(ClientSettings.sounds() ? "Sounds: on" : "Sounds: off"), b ->
                {
                    ClientSettings.setSounds(!ClientSettings.sounds());
                    QuestSounds.click();
                    rebuildWidgets();
                }).bounds(sx0, bottom - 34, sx1 - sx0, 16)
                .tooltip(Tooltip.create(Component.literal("The book's page, click, hover and completion sounds"))).build());
        if (page == BookState.Page.LESSON)
        {
            addRenderableWidget(Button.builder(Component.literal("< Lessons"), b -> back()).bounds(cx0, bodyTop, 58, 16).build());
            int count = chapter().map(c -> BookIndex.lessons(c).size()).orElse(0);
            if (count > 1)
            {
                addRenderableWidget(Button.builder(Component.literal("<"), b -> openLesson((lessonIndex + count - 1) % count))
                        .bounds(cx1 - 34, bodyTop, 16, 16).tooltip(Tooltip.create(Component.literal("Previous lesson"))).build());
                addRenderableWidget(Button.builder(Component.literal(">"), b -> openLesson((lessonIndex + 1) % count))
                        .bounds(cx1 - 16, bodyTop, 16, 16).tooltip(Tooltip.create(Component.literal("Next lesson"))).build());
            }
        }
        else if (page == BookState.Page.MAP && chapterId != null)
        {
            addRenderableWidget(Button.builder(Component.literal("< Back"), b -> back()).bounds(cx0, bodyTop, 50, 16).build());
        }
        refreshCardButtons();
    }

    /** The summary panel covers the book: its buttons hide until it closes. */
    private void hideWidgetsUnderPanel()
    {
        if (summary == null)
        {
            return;
        }
        for (GuiEventListener child : children())
        {
            if (child instanceof AbstractWidget widget)
            {
                widget.visible = false;
            }
        }
        setFocused(null);
    }

    /** Adds a top-bar button ending at {@code right}; returns where the next one ends. */
    private int topButton(int right, int w, String label, Button.OnPress press, String tooltip)
    {
        addRenderableWidget(Button.builder(Component.literal(label), press).bounds(right - w, topY + 1, w, 16)
                .tooltip(Tooltip.create(Component.literal(tooltip))).build());
        return right - w - 3;
    }

    private static String objectiveKey()
    {
        return ClientKeys.TOGGLE_OBJECTIVE.isUnbound() ? "not bound (set it in Controls)"
                : ClientKeys.TOGGLE_OBJECTIVE.getTranslatedKeyMessage().getString();
    }

    /** The selected quest's buttons, pinned to the bottom of its card. */
    private void refreshCardButtons()
    {
        cardButtons.forEach(this::removeWidget);
        cardButtons.clear();
        cardButtonsTop = bottom;
        addCardButtons();
        hideWidgetsUnderPanel();
    }

    private void addCardButtons()
    {
        Optional<Quest> quest = page == BookState.Page.LESSON ? selected() : Optional.empty();
        if (quest.isEmpty())
        {
            return;
        }
        Quest q = quest.get();
        int x = cardX0 + 4;
        int w = cx1 - cardX0 - 8;
        int y = bottom - 16;
        if (q.kind() == QuestKind.READ)
        {
            boolean done = QuestClient.progress().isDone(q.id());
            cardButtons.add(addRenderableWidget(Button.builder(Component.literal(done ? "Mark not done" : "Mark done"), b ->
            {
                if (QuestClient.progress().isDone(q.id()))
                {
                    QuestClient.reset(q);
                }
                else if (QuestClient.complete(q))
                {
                    QuestFeedback.completed(List.of(q));
                }
            }).bounds(x, y, w, 16).build()));
            y -= 18;
        }
        Optional<ItemStack> jeiItem = JeiBridge.available() && (q.kind().targetsItem() || q.kind().targetsBlock())
                ? BookDraw.item(q.target().id()) : Optional.empty();
        if (jeiItem.isPresent())
        {
            int half = (w - 2) / 2;
            cardButtons.add(addRenderableWidget(Button.builder(Component.literal("Ask tutor"), b -> askTutor(q))
                    .bounds(x, y, half, 16).build()));
            cardButtons.add(addRenderableWidget(Button.builder(Component.literal("Show in JEI"), b -> JeiBridge.showRecipes(jeiItem.get()))
                    .bounds(x + half + 2, y, w - half - 2, 16).build()));
        }
        else
        {
            cardButtons.add(addRenderableWidget(Button.builder(Component.literal("Ask tutor"), b -> askTutor(q))
                    .bounds(x, y, w, 16).build()));
        }
        cardButtonsTop = y - 3;
    }

    // ------------------------------------------------------------------ navigation

    /** Opens the book where it was left in this world; else at the next available quest; else at the first chapter. */
    private void restore()
    {
        Optional<QuestGraph> graph = QuestClient.graph();
        if (graph.isEmpty())
        {
            return;
        }
        restored = true;
        Optional<BookState.Resolved> saved = BookMemory.state().resolve(graph.get());
        if (saved.isPresent())
        {
            BookState.Resolved r = saved.get();
            page = r.page();
            chapterId = r.chapter();
            lessonIndex = r.lesson();
            selectedQuest = r.quest();
            beforeMap = page == BookState.Page.MAP && selectedQuest != null ? BookState.Page.LESSON : BookState.Page.CHAPTER;
            pathScroll.set(0);
            if (page == BookState.Page.LESSON && selectedQuest != null)
            {
                scrollTo(selectedQuest, false);
            }
            return;
        }
        Optional<ContinueRule.Target> next = ContinueRule.next(graph.get(), QuestClient.progress(), null);
        if (next.isPresent())
        {
            show(next.get().chapterId(), next.get().lesson(), next.get().questId());
            return;
        }
        List<Chapter> chapters = BookIndex.chapters(graph.get());
        page = chapters.isEmpty() ? BookState.Page.MAP : BookState.Page.CHAPTER;
        chapterId = chapters.isEmpty() ? null : chapters.get(0).modId();
        lessonIndex = 0;
        selectedQuest = null;
    }

    /** Remembers the page in this world's book state (saved when the book closes). */
    private void remember()
    {
        String lesson = chapter().map(c -> BookIndex.lesson(c, lessonIndex).name()).orElse("");
        boolean keepQuest = page == BookState.Page.LESSON || (page == BookState.Page.MAP && beforeMap == BookState.Page.LESSON);
        BookMemory.update(new BookState(page, chapterId, lesson, lessonIndex, keepQuest ? selectedQuest : "", BookMemory.hud(),
                BookMemory.state().seen()));
    }

    private void show(String chapter, int lesson, String quest)
    {
        page = BookState.Page.LESSON;
        chapterId = chapter;
        lessonIndex = lesson;
        selectedQuest = quest;
        cardScroll.set(0);
        pathScroll.set(0);
        if (quest != null)
        {
            scrollTo(quest, false);
        }
    }

    /** Scrolls the path so the quest's node sits in the middle of the view, gliding there or at once. */
    private void scrollTo(String questId, boolean glide)
    {
        chapter().ifPresent(c ->
        {
            LessonPath.Layout layout = LessonPath.of(BookIndex.quests(c, BookIndex.lesson(c, lessonIndex)));
            layout.node(questId).ifPresent(n ->
            {
                int target = Math.max(0, nodeTop(n) - (bottom - pageTop) / 2);
                if (glide)
                {
                    pathScroll.glideTo(target, now);
                }
                else
                {
                    pathScroll.set(target);
                }
            });
        });
    }

    /** Where a node's centre is in the path's scrolled content. */
    private static int nodeTop(LessonPath.Node n)
    {
        return 4 + 14 + STAR_R + 2 + n.row() * ROW_H;
    }

    /** Glides the path just enough to show the quest's node with a row to spare, if it is out of view. */
    private void reveal(String questId)
    {
        chapter().ifPresent(c -> LessonPath.of(BookIndex.quests(c, BookIndex.lesson(c, lessonIndex))).node(questId).ifPresent(n ->
        {
            int y = nodeTop(n);
            int view = bottom - pageTop;
            int scroll = pathScroll.value();
            if (y - ROW_H < scroll)
            {
                pathScroll.glideTo(y - ROW_H, now);
            }
            else if (y + ROW_H > scroll + view)
            {
                pathScroll.glideTo(y + ROW_H - view, now);
            }
        }));
    }

    private void openChapter(String modId)
    {
        boolean turn = page != BookState.Page.CHAPTER || !Objects.equals(chapterId, modId);
        page = BookState.Page.CHAPTER;
        chapterId = modId;
        lessonIndex = 0;
        lessonFocus = -1;
        selectedQuest = null;
        pageScroll.set(0);
        remember();
        rebuildWidgets();
        if (turn)
        {
            QuestSounds.pageTurn();
        }
    }

    private void openLesson(int index)
    {
        page = BookState.Page.LESSON;
        lessonIndex = index;
        selectedQuest = null;
        pathScroll.set(0);
        cardScroll.set(0);
        remember();
        rebuildWidgets();
        QuestSounds.pageTurn();
    }

    private void openMap()
    {
        if (page != BookState.Page.MAP)
        {
            beforeMap = page;
            QuestSounds.pageTurn();
        }
        page = BookState.Page.MAP;
        map.reset();
        remember();
        rebuildWidgets();
    }

    /** One page up: a lesson goes back to its chapter, the map to the page it was opened from. */
    private void back()
    {
        if (page == BookState.Page.LESSON)
        {
            page = BookState.Page.CHAPTER;
            lessonFocus = lessonIndex;
            selectedQuest = null;
        }
        else if (page == BookState.Page.MAP && chapterId != null)
        {
            page = beforeMap == BookState.Page.LESSON ? BookState.Page.LESSON : BookState.Page.CHAPTER;
        }
        else
        {
            return;
        }
        remember();
        rebuildWidgets();
        QuestSounds.pageTurn();
    }

    private void select(String questId)
    {
        if (!Objects.equals(selectedQuest, questId))
        {
            QuestSounds.click();
        }
        selectedQuest = questId;
        cardScroll.set(0);
        remember();
        refreshCardButtons();
    }

    /** Opens the chapter and lesson holding {@code questId} and selects it. */
    @Override
    public void open(String questId)
    {
        QuestClient.graph().flatMap(g -> BookIndex.locate(g, questId)).ifPresent(where ->
        {
            if (page == BookState.Page.LESSON && where.chapterId().equals(chapterId) && where.lesson() == lessonIndex)
            {
                select(questId);
                reveal(questId);
                return;
            }
            show(where.chapterId(), where.lesson(), questId);
            remember();
            rebuildWidgets();
            QuestSounds.pageTurn();
        });
    }

    @Override
    public void tick(Quest quest, SubTask task)
    {
        if (QuestClient.completeTask(quest.id(), task.id()))
        {
            QuestSounds.click();
        }
    }

    private void continueQuest()
    {
        Optional<QuestGraph> graph = QuestClient.graph();
        Optional<ContinueRule.Target> next = graph.flatMap(g -> ContinueRule.next(g, QuestClient.progress(), chapterId));
        if (next.isEmpty())
        {
            flash(graph.isEmpty() ? "No tutorial yet." : "Nothing to do now: every quest is done or locked.");
            return;
        }
        boolean turn = page != BookState.Page.LESSON || !next.get().chapterId().equals(chapterId) || next.get().lesson() != lessonIndex;
        show(next.get().chapterId(), next.get().lesson(), next.get().questId());
        remember();
        rebuildWidgets();
        if (turn)
        {
            QuestSounds.pageTurn();
        }
        else
        {
            QuestSounds.click();
        }
    }

    private void flash(String text)
    {
        flash = text;
        flashUntil = System.currentTimeMillis() + 4000;
    }

    private Optional<Chapter> chapter()
    {
        return chapterId == null ? Optional.empty() : QuestClient.graph().flatMap(g -> g.chapter(chapterId));
    }

    private Optional<Quest> selected()
    {
        return selectedQuest == null ? Optional.empty() : QuestClient.graph().flatMap(g -> g.quest(selectedQuest));
    }

    private QuestStatus status(Quest q, QuestGraph graph)
    {
        return statuses.computeIfAbsent(q.id(), k -> QuestClient.progress().status(q, graph));
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick)
    {
        now = Util.getMillis();
        frameDt = lastFrame < 0 ? 0 : Math.min(100, now - lastFrame);
        lastFrame = now;
        Optional<QuestGraph> graph = QuestClient.graph();
        if (seenRevision != QuestClient.revision())
        {
            seenRevision = QuestClient.revision();
            statuses.clear();
            titles.clear();
            matched.clear();
            if (graph.isPresent() && page != BookState.Page.MAP && chapter().isEmpty())
            {
                restored = false;
            }
            if (selectedQuest != null && selected().isEmpty())
            {
                selectedQuest = null;
            }
            if (!restored && graph.isPresent())
            {
                restore();
                rebuildWidgets();
            }
            else
            {
                refreshCardButtons();
            }
        }
        hits.begin(mouseX, mouseY);
        renderBackground(g);
        drawFrame(g);
        if (graph.isEmpty())
        {
            g.drawCenteredString(font, QuestClient.building() ? "Building the tutorial for this modpack..."
                    : "No tutorial yet. Join a world, or run /aitutor quests rebuild.", (cx0 + cx1) / 2, (bodyTop + bottom) / 2, WHITE);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }
        QuestProgress progress = QuestClient.progress();
        if (fresh == null)
        {
            fresh = new HashSet<>(Unlocks.fresh(BookMemory.state().seen(), Unlocks.available(graph.get(), progress)));
        }
        if (summary == null)
        {
            QuestFeedback.nextFinished().flatMap(lesson -> summarise(graph.get(), progress, lesson)).ifPresent(this::openSummary);
        }
        renderTopLine(g, graph.get(), progress);
        renderSidebar(g, graph.get(), progress);
        switch (page)
        {
            case CHAPTER -> renderChapterPage(g, graph.get(), progress);
            case LESSON -> renderLessonPage(g, graph.get(), progress);
            case MAP -> renderMapPage(g, graph.get(), progress);
        }
        super.render(g, mouseX, mouseY, partialTick);
        if (summary != null)
        {
            renderSummary(g);
        }
        boolean overWidget = overWidget(mouseX, mouseY);
        if (hoverSound.hover(overWidget ? null : hits.keyAt(mouseX, mouseY), now))
        {
            QuestSounds.hover();
        }
        Hits.Hit hit = hits.at(mouseX, mouseY);
        if (hit != null && hit.tooltip() != null && !overWidget)
        {
            g.pose().pushPose();
            g.pose().translate(0, 0, 500);
            g.renderComponentTooltip(font, hit.tooltip().get(), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    /** Quests unlocked since the last opening that no node has flashed for yet. */
    private boolean waiting(Quest q)
    {
        return fresh != null && fresh.contains(q.id()) && !flashed.contains(q.id());
    }

    private boolean anyWaiting(List<Quest> quests)
    {
        return fresh != null && !fresh.isEmpty() && quests.stream().anyMatch(this::waiting);
    }

    /** A small pulsing dot: this chapter or lesson has quests unlocked since the last opening. */
    private void newDot(GuiGraphics g, int x, int y)
    {
        g.fill(x - 2, y - 2, x + 3, y + 3, 0xFF000000);
        g.fill(x - 1, y - 1, x + 2, y + 2, BookDraw.alpha(BookDraw.AVAILABLE, 0.55 + 0.45 * Motion.pulse(now, PULSE_MILLIS)));
    }

    private boolean overWidget(double x, double y)
    {
        for (GuiEventListener child : children())
        {
            if (child instanceof AbstractWidget widget && widget.visible && widget.isMouseOver(x, y))
            {
                return true;
            }
        }
        return false;
    }

    /** The book: a leather cover, the chapter list on the left page, the open page on the right. */
    private void drawFrame(GuiGraphics g)
    {
        g.fill(fx0 - 1, fy0 - 1, fx1 + 1, fy1 + 1, COVER_EDGE);
        g.fill(fx0, fy0, fx1, fy1, COVER);
        g.renderOutline(fx0 + 2, fy0 + 2, fx1 - fx0 - 4, fy1 - fy0 - 4, COVER_LIGHT);
        g.fill(sx0 - 2, topY - 2, sx1 + 2, bottom + 2, SIDE_PAGE);
        g.fill(cx0 - 2, topY - 2, cx1 + 2, bottom + 2, PAGE);
        g.fill(sx1 + 2, topY - 2, cx0 - 2, bottom + 2, COVER_EDGE);
        g.hLine(sx0, sx1 - 1, bodyTop - 3, RULE);
        g.hLine(cx0, cx1 - 1, bodyTop - 3, RULE);
    }

    /** Left of the top-bar buttons: a passing message, the update in progress, or the pack's progress. */
    private void renderTopLine(GuiGraphics g, QuestGraph graph, QuestProgress progress)
    {
        String text;
        int color;
        if (System.currentTimeMillis() < flashUntil)
        {
            text = flash;
            color = 0xE0B030;
        }
        else if (QuestClient.building())
        {
            text = "Updating the tutorial...";
            color = MUTED;
        }
        else
        {
            text = progress.doneIn(graph) + "/" + graph.questCount() + " quests done";
            color = MUTED;
        }
        g.drawString(font, TextWrap.ellipsize(text, topButtonsX - cx0 - 4, font::width), cx0 + 2, topY + 5, color, false);
    }

    private void renderSidebar(GuiGraphics g, QuestGraph graph, QuestProgress progress)
    {
        int top = bodyTop;
        int listBottom = bottom - SIDE_BUTTONS;
        int scroll = sideScroll.update(now, Math.max(0, sideContent - (listBottom - top)));
        g.enableScissor(sx0, top, sx1, listBottom);
        hits.pushClip(sx0, top, sx1, listBottom);
        int y = top + 1 - scroll;
        int w = sx1 - sx0;
        for (BookIndex.Group group : BookIndex.groups(graph))
        {
            g.drawString(font, group.name().toUpperCase(Locale.ROOT), sx0 + 3, y + 2, HEADING, false);
            y += 13;
            for (Chapter c : group.chapters())
            {
                int rowBottom = y + SIDE_ROW - 1;
                if (!Clicks.visible(y, rowBottom, top, listBottom, 0))
                {
                    y += SIDE_ROW;
                    continue;
                }
                if (c.modId().equals(chapterId) && page != BookState.Page.MAP)
                {
                    g.fill(sx0, y, sx1, rowBottom, 0x40E0C080);
                }
                else if (hits.hover(sx0, y, sx1, rowBottom))
                {
                    g.fill(sx0, y, sx1, rowBottom, 0x20FFFFFF);
                }
                g.renderItem(BookDraw.stack(c.icon()), sx0 + 2, y + 2);
                g.drawString(font, TextWrap.ellipsize(c.title(), w - 25, font::width), sx0 + 21, y + 3, matches(c) ? WHITE : FAINT, false);
                double fraction = progress.fractionDone(c);
                BookDraw.bar(g, sx0 + 21, y + 14, w - 25, 3, fraction, fraction >= 1 ? BookDraw.DONE : 0xFFC09040);
                if (anyWaiting(c.quests()))
                {
                    newDot(g, sx0 + 4, y + 4);
                }
                String id = c.modId();
                hits.add("c:" + id, sx0, y, sx1, rowBottom, () -> openChapter(id), () -> chapterTooltip(c, progress));
                y += SIDE_ROW;
            }
            y += 4;
        }
        sideContent = y + scroll - top;
        hits.popClip();
        g.disableScissor();
        BookDraw.scrollbar(g, sx1 - 2, top, listBottom, sideContent, scroll);
    }

    private List<Component> chapterTooltip(Chapter c, QuestProgress progress)
    {
        long done = c.quests().stream().filter(q -> progress.isDone(q.id())).count();
        int lessons = BookIndex.lessons(c).size();
        return List.of(Component.literal(c.title()),
                Component.literal(done + " of " + c.quests().size() + " quests done, " + lessons + (lessons == 1 ? " lesson" : " lessons"))
                        .withStyle(ChatFormatting.GRAY));
    }

    /** A chapter: its icon, title, progress and summary, then its lessons, each with a progress bar. */
    private void renderChapterPage(GuiGraphics g, QuestGraph graph, QuestProgress progress)
    {
        Optional<Chapter> open = chapter();
        if (open.isEmpty())
        {
            g.drawCenteredString(font, "Choose a chapter on the left.", (cx0 + cx1) / 2, (bodyTop + bottom) / 2, MUTED);
            return;
        }
        Chapter chapter = open.get();
        int top = bodyTop;
        int scroll = pageScroll.update(now, Math.max(0, pageContent - (bottom - top)));
        g.enableScissor(cx0, top, cx1, bottom);
        hits.pushClip(cx0, top, cx1, bottom);
        int x = cx0 + 4;
        int w = cx1 - cx0 - 10;
        int y0 = top + 2 - scroll;
        BookDraw.item(g, BookDraw.stack(chapter.icon()), x, y0, 2f);
        int ty = text(g, Component.literal(chapter.title()).withStyle(ChatFormatting.BOLD), x + 40, y0 + 2, w - 40, WHITE);
        List<Chapter.Section> lessons = BookIndex.lessons(chapter);
        long done = chapter.quests().stream().filter(q -> progress.isDone(q.id())).count();
        String stats = done + "/" + chapter.quests().size() + " quests done · " + lessons.size()
                + (lessons.size() == 1 ? " lesson" : " lessons");
        g.drawString(font, TextWrap.ellipsize(stats, w - 40, font::width), x + 40, ty + 1, MUTED, false);
        BookDraw.bar(g, x + 40, ty + 12, Math.min(160, w - 40), 4, progress.fractionDone(chapter), BookDraw.DONE);
        int y = Math.max(y0 + 36, ty + 20);
        if (!chapter.summary().isBlank())
        {
            y = text(g, Component.literal(chapter.summary()), x, y, w, 0xD8D0C0) + 4;
        }
        g.drawString(font, "LESSONS", x, y + 2, HEADING, false);
        y += 14;
        int barW = 44;
        lessonRowTops.clear();
        for (int i = 0; i < lessons.size(); i++)
        {
            lessonRowTops.add(y - y0);
            if (!Clicks.visible(y, y + LESSON_ROW, top, bottom, 0))
            {
                y += LESSON_ROW;
                continue;
            }
            Chapter.Section lesson = lessons.get(i);
            List<Quest> quests = BookIndex.quests(chapter, lesson);
            List<Quest> ordered = LessonPath.order(quests);
            BookIndex.LessonProgress lp = BookIndex.progress(quests, progress, graph);
            Optional<Quest> milestone = LessonPath.milestone(ordered).flatMap(chapter::quest);
            String icon = milestone.map(Quest::icon).orElse(ordered.isEmpty() ? "" : ordered.get(0).icon());
            NodeShape shape = milestone.map(m -> NodeShape.of(m, true)).orElse(NodeShape.CIRCLE);
            boolean shown = quests.stream().anyMatch(this::matches)
                    && (!availableOnly || quests.stream().anyMatch(q -> status(q, graph) == QuestStatus.AVAILABLE));
            int rowBottom = y + LESSON_ROW - 3;
            boolean hover = hits.hover(x - 2, y, x + w + 2, rowBottom);
            g.fill(x - 2, y, x + w + 2, rowBottom, hover ? 0x30FFFFFF : 0x14FFFFFF);
            if (i == lessonFocus)
            {
                g.renderOutline(x - 2, y, w + 4, rowBottom - y, BookDraw.alpha(0xFFFFFF, 0.5 + 0.4 * Motion.pulse(now, PULSE_MILLIS)));
            }
            double lift = Motion.outCubic(glow.toward("l:" + chapter.modId() + "/" + i, hover, frameDt));
            g.pose().pushPose();
            BookDraw.scaleAround(g, x + 13, y + 14, 1 + 0.12 * lift);
            BookDraw.node(g, shape, x + 13, y + 14, shape == NodeShape.STAR ? 13 : 11, BookDraw.statusColor(lp.status()),
                    BookDraw.stack(icon), !shown);
            g.pose().popPose();
            if (anyWaiting(quests))
            {
                newDot(g, x + 3, y + 4);
            }
            String count = lp.done() + "/" + lp.total();
            int textW = w - 32 - barW - font.width(count) - 10;
            String name = (i + 1) + ". " + lesson.name();
            g.drawString(font, Component.literal(TextWrap.ellipsize(name, textW,
                    s -> font.width(Component.literal(s).withStyle(ChatFormatting.BOLD)))).withStyle(ChatFormatting.BOLD),
                    x + 32, y + 4, shown ? WHITE : FAINT, false);
            String sub = !lesson.goal().isBlank() ? lesson.goal() : !lesson.intro().isBlank() ? lesson.intro()
                    : quests.size() + (quests.size() == 1 ? " quest" : " quests");
            g.drawString(font, TextWrap.ellipsize(sub, textW, font::width), x + 32, y + 16, shown ? MUTED : FAINT, false);
            g.drawString(font, count, x + w - font.width(count), y + 10, MUTED, false);
            BookDraw.bar(g, x + w - font.width(count) - 4 - barW, y + 12, barW, 4, lp.fraction(),
                    lp.complete() ? BookDraw.DONE : BookDraw.AVAILABLE);
            int index = i;
            hits.add("l:" + index, x - 2, y, x + w + 2, rowBottom, () -> openLesson(index), () -> lessonTooltip(lesson, lp));
            y += LESSON_ROW;
        }
        pageContent = y - y0 + 6;
        hits.popClip();
        g.disableScissor();
        BookDraw.scrollbar(g, cx1 - 3, top, bottom, pageContent, scroll);
    }

    private List<Component> lessonTooltip(Chapter.Section lesson, BookIndex.LessonProgress lp)
    {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(lesson.name()));
        if (!lesson.goal().isBlank())
        {
            lines.add(Component.literal("Goal: " + lesson.goal()).withStyle(ChatFormatting.GOLD));
        }
        lines.add(Component.literal(lp.done() + " of " + lp.total() + " quests done").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("Click to open the lesson").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    /** A lesson: its quests as a path on the left, the selected quest's card (or the lesson's overview) on the right. */
    private void renderLessonPage(GuiGraphics g, QuestGraph graph, QuestProgress progress)
    {
        Optional<Chapter> open = chapter();
        if (open.isEmpty())
        {
            return;
        }
        Chapter chapter = open.get();
        List<Chapter.Section> lessons = BookIndex.lessons(chapter);
        lessonIndex = Mth.clamp(lessonIndex, 0, lessons.size() - 1);
        Chapter.Section lesson = lessons.get(lessonIndex);
        List<Quest> quests = BookIndex.quests(chapter, lesson);
        Set<String> ids = quests.stream().map(Quest::id).collect(Collectors.toSet());
        Map<String, Quest> byId = new HashMap<>();
        quests.forEach(q -> byId.put(q.id(), q));
        LessonPath.Layout layout = LessonPath.of(quests);
        BookIndex.LessonProgress lp = BookIndex.progress(quests, progress, graph);

        int hx = cx0 + 62;
        int hw = (lessons.size() > 1 ? cx1 - 38 : cx1) - hx;
        String header = chapter.title() + " · " + (lessonIndex + 1) + "/" + lessons.size() + " " + lesson.name();
        g.drawString(font, TextWrap.ellipsize(header, hw, font::width), hx, bodyTop + 4, WHITE, false);

        int top = pageTop;
        // The path's height is known from the layout, so a restored scroll is not cut off on the first frame.
        pathContent = 22 + layout.nodes().size() * ROW_H;
        int scroll = pathScroll.update(now, Math.max(0, pathContent - (bottom - top)));
        g.enableScissor(cx0, top, pathX1, bottom);
        hits.pushClip(cx0, top, pathX1, bottom);
        int y0 = top + 4 - scroll;
        String done = lp.done() + "/" + lp.total() + " done";
        g.drawString(font, done, cx0 + 4, y0, MUTED, false);
        BookDraw.bar(g, cx0 + 8 + font.width(done), y0 + 3, Mth.clamp(pathX1 - cx0 - 16 - font.width(done), 10, 80), 3,
                lp.fraction(), lp.complete() ? BookDraw.DONE : BookDraw.AVAILABLE);
        int rowsTop = y0 + 14;
        int step = pathX1 - cx0 >= 170 ? 8 : 4;
        int baseX = cx0 + 6 + layout.lanes() * LANE_GAP + STAR_R + 2;
        Map<String, int[]> at = new HashMap<>();
        for (LessonPath.Node n : layout.nodes())
        {
            at.put(n.questId(), new int[]{baseX + n.step() * step, rowsTop + STAR_R + 2 + n.row() * ROW_H});
        }
        // Lines first, then nodes and titles, so no line is ever drawn over text. What lies outside the view is skipped.
        for (LessonPath.Edge e : layout.edges())
        {
            int[] a = at.get(e.from());
            int[] b = at.get(e.to());
            if (!Clicks.visible(a[1], b[1], top, bottom, STAR_R))
            {
                continue;
            }
            NodeShape sa = shape(byId.get(e.from()), layout);
            NodeShape sb = shape(byId.get(e.to()), layout);
            int color = progress.isDone(e.from()) ? BookDraw.LINE_DONE : BookDraw.LINE;
            if (e.direct())
            {
                BookDraw.line(g, a[0], a[1] + below(sa), b[0], b[1] - above(sb), 2, color);
            }
            else
            {
                int lx = baseX - STAR_R - 4 - e.lane() * LANE_GAP;
                g.fill(lx, a[1], a[0] - side(sa), a[1] + 1, color);
                g.fill(lx, a[1], lx + 1, b[1] + 1, color);
                g.fill(lx, b[1], b[0] - side(sb), b[1] + 1, color);
            }
        }
        double pulse = Motion.pulse(now, PULSE_MILLIS);
        for (LessonPath.Node n : layout.nodes())
        {
            Quest q = byId.get(n.questId());
            int[] p = at.get(q.id());
            if (!Clicks.visible(p[1] - ROW_H / 2, p[1] + ROW_H / 2, top, bottom, STAR_R))
            {
                continue;
            }
            QuestStatus st = status(q, graph);
            boolean milestone = layout.milestone().map(q.id()::equals).orElse(false);
            NodeShape shape = NodeShape.of(q, milestone);
            int r = radius(shape);
            boolean shown = matches(q) && (!availableOnly || st == QuestStatus.AVAILABLE);
            String key = "q:" + q.id();
            boolean hover = hits.hover(p[0] - r, p[1] - r, p[0] + r, p[1] + r);
            double lift = Motion.outCubic(glow.toward(key, hover, frameDt));
            g.pose().pushPose();
            BookDraw.scaleAround(g, p[0], p[1], 1 + 0.15 * lift);
            if (fresh != null && fresh.contains(q.id()))
            {
                // Unlocked since the book was last open: a ring that spreads and fades, once.
                flashed.add(q.id());
                double f = glow.once("new:" + q.id(), now);
                if (f > 0)
                {
                    BookDraw.shape(g, shape, p[0], p[1], r + 3 + (int) Math.round((1 - f) * 9), BookDraw.alpha(BookDraw.AVAILABLE, 0.8 * f));
                }
            }
            if (q.id().equals(selectedQuest))
            {
                BookDraw.shape(g, shape, p[0], p[1], r + 5 + (int) Math.round(pulse * 2), BookDraw.alpha(0xFFFFFF, 0.15 + 0.3 * pulse));
                BookDraw.shape(g, shape, p[0], p[1], r + 3, 0xFFFFFFFF);
            }
            else if (lift > 0)
            {
                BookDraw.shape(g, shape, p[0], p[1], r + 2, BookDraw.alpha(0xFFFFFF, 0.56 * lift));
            }
            BookDraw.node(g, shape, p[0], p[1], r, BookDraw.statusColor(st), BookDraw.stack(q.icon()), !shown);
            g.pose().popPose();
            Supplier<List<Component>> tip = () -> nodeTooltip(q, st, milestone);
            hits.add(key, p[0] - r, p[1] - r, p[0] + r, p[1] + r, () -> select(q.id()), tip);

            int lx = p[0] + r + 5;
            List<String> lines = title(q, pathX1 - 4 - lx);
            List<LessonPath.Badge> badges = LessonPath.badges(graph, ids, q);
            int h = lines.size() * 9 + (badges.isEmpty() ? 0 : 11);
            int ly = p[1] - h / 2;
            int color = !shown ? FAINT : q.role() == QuestRole.CORE ? WHITE : 0xC8C0B0;
            int widest = 0;
            for (String line : lines)
            {
                MutableComponent c = Component.literal(line);
                if (q.role() != QuestRole.CORE)
                {
                    c.withStyle(ChatFormatting.ITALIC);
                }
                g.drawString(font, c, lx, ly, color, false);
                widest = Math.max(widest, font.width(c));
                ly += 9;
            }
            hits.add(key, lx, p[1] - h / 2, lx + widest + 1, p[1] - h / 2 + lines.size() * 9, () -> select(q.id()), tip);
            int bx = lx;
            for (int i = 0; i < Math.min(MAX_BADGES, badges.size()); i++)
            {
                LessonPath.Badge badge = badges.get(i);
                Optional<Quest> other = graph.quest(badge.questId());
                if (other.isEmpty())
                {
                    continue;
                }
                int frame = progress.isDone(badge.questId()) ? BookDraw.DONE : badge.link() ? BookDraw.LINK : BookDraw.ELSEWHERE;
                BookDraw.badge(g, bx, ly + 1, frame, BookDraw.stack(other.get().icon()));
                hits.add("b:" + q.id() + ">" + badge.questId(), bx, ly + 1, bx + 10, ly + 11, () -> open(badge.questId()),
                        () -> badgeTooltip(graph, chapter, q, badge, other.get()));
                bx += 12;
            }
            if (badges.size() > MAX_BADGES)
            {
                g.drawString(font, "+" + (badges.size() - MAX_BADGES), bx + 1, ly + 2, MUTED, false);
            }
        }
        hits.popClip();
        g.disableScissor();
        BookDraw.scrollbar(g, pathX1 - 2, top, bottom, pathContent, scroll);

        g.fill(cardX0, top, cx1, bottom, CARD);
        g.fill(cardX0, top, cardX0 + 1, bottom, RULE);
        if (!Objects.equals(cardFor, selectedQuest))
        {
            cardFor = selectedQuest;
            cardAnim = Anim.from(now, CARD_SLIDE_MILLIS);
        }
        // The card slides in from the right when another quest is chosen.
        int slide = (int) Math.round((1 - cardAnim.eased(now, Motion::outCubic)) * CARD_SLIDE_PX);
        int cscroll = cardScroll.update(now, Math.max(0, cardContent - (cardButtonsTop - top)));
        g.enableScissor(cardX0 + 1, top, cx1, cardButtonsTop);
        hits.pushClip(cardX0 + 1, top, cx1, cardButtonsTop);
        int cy0 = top + 5 - cscroll;
        int cw = cx1 - cardX0 - 13;
        int cx = cardX0 + 6 + slide;
        QuestCard card = new QuestCard(font, hits, graph, progress, q -> status(q, graph), this);
        Quest chosen = selectedQuest == null ? null : byId.get(selectedQuest);
        int end = chosen != null
                ? card.quest(g, chapter, lesson, ids, chosen, layout.milestone().map(chosen.id()::equals).orElse(false), cx, cy0, cw)
                : card.lesson(g, chapter, lesson, lessonIndex, lessons.size(), lp, layout.milestone().map(byId::get), cx, cy0, cw);
        cardContent = end - cy0 + 8;
        hits.popClip();
        g.disableScissor();
        BookDraw.scrollbar(g, cx1 - 3, top, cardButtonsTop, cardContent, cscroll);
    }

    private static NodeShape shape(Quest q, LessonPath.Layout layout)
    {
        return NodeShape.of(q, layout.milestone().map(q.id()::equals).orElse(false));
    }

    private static int radius(NodeShape shape)
    {
        return shape == NodeShape.STAR ? STAR_R : NODE_R;
    }

    /** How far below the centre a line leaves a node (a star's lower edge is its notch between the points). */
    private static int below(NodeShape shape)
    {
        int r = radius(shape);
        return switch (shape)
        {
            case STAR -> r * 2 / 3;
            case HEXAGON -> r * 7 / 8;
            default -> r;
        };
    }

    private static int above(NodeShape shape)
    {
        int r = radius(shape);
        return switch (shape)
        {
            case STAR -> r * 9 / 10 - 1;
            case HEXAGON -> r * 7 / 8;
            default -> r;
        };
    }

    private static int side(NodeShape shape)
    {
        int r = radius(shape);
        return shape == NodeShape.STAR ? r * 3 / 4 : r;
    }

    /** The quest's title in at most two lines of {@code width}. */
    private List<String> title(Quest q, int width)
    {
        return titles.computeIfAbsent(q.id() + "|" + width, k -> TextWrap.wrap(q.title(), Math.max(20, width), font::width, 2));
    }

    private List<Component> nodeTooltip(Quest q, QuestStatus st, boolean milestone)
    {
        return List.of(Component.literal(q.title()),
                Component.literal(BookDraw.statusText(st) + " · " + BookDraw.roleText(q.role()) + (milestone ? ", milestone" : ""))
                        .withStyle(ChatFormatting.GRAY),
                Component.literal(BookDraw.goal(q)).withStyle(ChatFormatting.DARK_GRAY));
    }

    /** What a badge on {@code quest} points to: the other quest, where it is, why it is linked, and its status. */
    private List<Component> badgeTooltip(QuestGraph graph, Chapter chapter, Quest quest, LessonPath.Badge badge, Quest other)
    {
        Optional<BookIndex.Location> where = BookIndex.locate(graph, other.id());
        String place = where.map(w -> w.chapterId().equals(chapter.modId())
                ? "lesson \"" + BookIndex.lesson(chapter, w.lesson()).name() + "\""
                : graph.chapter(w.chapterId()).map(Chapter::title).orElse(w.chapterId())).orElse("");
        String what = badge.link() ? "Recommended first, from " + place : "Needed first, in " + place;
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(other.title()));
        lines.add(Component.literal(what).withStyle(badge.link() ? ChatFormatting.BLUE : ChatFormatting.LIGHT_PURPLE));
        if (badge.link())
        {
            graph.linksInto(quest.id()).stream().filter(l -> l.needs().equals(other.id()) && !l.reason().isBlank()).findFirst()
                    .ifPresent(l -> lines.add(Component.literal(l.reason()).withStyle(ChatFormatting.GRAY)));
        }
        lines.add(Component.literal(BookDraw.statusText(status(other, graph)) + " · click to open").withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private void renderMapPage(GuiGraphics g, QuestGraph graph, QuestProgress progress)
    {
        String header = "Pack map · " + com.mctutor.quest.MainPath.modChapters(graph.chapters()).size() + " mods · " + progress.doneIn(graph) + "/" + graph.questCount()
                + " quests done";
        int hx = chapterId != null ? cx0 + 54 : cx0 + 2;
        g.drawString(font, TextWrap.ellipsize(header, cx1 - hx, font::width), hx, bodyTop + 4, WHITE, false);
        map.render(g, font, graph, progress, q -> status(q, graph), c -> matches(c)
                        && (!availableOnly || c.quests().stream().anyMatch(q -> status(q, graph) == QuestStatus.AVAILABLE)),
                hits, this::openChapter, now, cx0, pageTop, cx1, bottom);
    }

    // ------------------------------------------------------------------ lesson summary

    /**
     * What the summary panel shows for a finished lesson: its chapter, name, icon and quest count,
     * the quests of other lessons it unlocked, and the next lesson of the chapter (-1 for none).
     */
    private record Summary(String chapterId, String chapterTitle, int lesson, String name, String icon, int quests,
                           List<Quest> unlocked, int next, String nextName)
    {
    }

    private Optional<Summary> summarise(QuestGraph graph, QuestProgress progress, LessonDone.Lesson finished)
    {
        return graph.chapter(finished.chapterId()).map(chapter ->
        {
            List<Chapter.Section> lessons = BookIndex.lessons(chapter);
            int index = Mth.clamp(finished.index(), 0, lessons.size() - 1);
            List<Quest> quests = BookIndex.quests(chapter, lessons.get(index));
            Set<String> own = quests.stream().map(Quest::id).collect(Collectors.toSet());
            List<Quest> unlocked = ProgressEvaluator.unlockedBy(graph, progress, quests).stream()
                    .filter(q -> !own.contains(q.id())).toList();
            int next = index + 1 < lessons.size() ? index + 1 : -1;
            return new Summary(chapter.modId(), chapter.title(), index, finished.name(), QuestFeedback.icon(chapter, index),
                    quests.size(), unlocked, next, next < 0 ? "" : lessons.get(next).name());
        });
    }

    private void openSummary(Summary s)
    {
        summary = s;
        summaryAnim = Anim.from(now, PANEL_MILLIS);
        hideWidgetsUnderPanel();
    }

    private void closeSummary()
    {
        summary = null;
        rebuildWidgets();
    }

    /** The panel's main action: the next lesson of the chapter, else Continue. */
    private void summaryNext()
    {
        Summary s = summary;
        closeSummary();
        if (s.next() >= 0)
        {
            chapterId = s.chapterId();
            openLesson(s.next());
        }
        else
        {
            continueQuest();
        }
    }

    /**
     * "Lesson complete!" over the dimmed book: the lesson's icon, name and chapter, its quest count,
     * the quests it unlocked (each opens its quest) and two buttons. It grows in with a small pop.
     */
    private void renderSummary(GuiGraphics g)
    {
        Summary s = summary;
        double t = summaryAnim.progress(now);
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(0, 0, width, height, BookDraw.alpha(0x000000, 0.55 * Motion.outCubic(t)));
        hits.add(null, 0, 0, width, height, () -> { }, null);
        int shownUnlocks = Math.min(4, s.unlocked().size());
        int pw = Math.min(240, cx1 - cx0 - 16);
        int ph = 92 + (shownUnlocks > 0 ? 12 + shownUnlocks * 18 + (s.unlocked().size() > shownUnlocks ? 10 : 0) : 0);
        int px = (cx0 + cx1) / 2 - pw / 2;
        int py = Math.max(topY, (topY + bottom) / 2 - ph / 2);
        double scale = Motion.outBack(t);
        BookDraw.scaleAround(g, px + pw / 2.0, py + ph / 2.0, Math.max(0.01, scale));
        g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, COVER_EDGE);
        g.fill(px, py, px + pw, py + ph, 0xFF2B2723);
        g.renderOutline(px + 2, py + 2, pw - 4, ph - 4, BookDraw.DONE);
        BookDraw.bigNode(g, NodeShape.STAR, px + 26, py + 30, 20, BookDraw.DONE, BookDraw.stack(s.icon()));
        int tx = px + 54;
        int tw = pw - 60;
        g.drawString(font, Component.literal("Lesson complete!").withStyle(ChatFormatting.BOLD), tx, py + 10, 0xE0B030, false);
        g.drawString(font, TextWrap.ellipsize(s.name(), tw, font::width), tx, py + 23, WHITE, false);
        g.drawString(font, TextWrap.ellipsize(s.chapterTitle(), tw, font::width), tx, py + 34, MUTED, false);
        String count = s.quests() + (s.quests() == 1 ? " quest done" : " quests done");
        g.drawString(font, count, tx, py + 45, MUTED, false);
        int y = py + 60;
        boolean live = t >= 1;
        if (shownUnlocks > 0)
        {
            g.drawString(font, "UNLOCKED", px + 8, y, HEADING, false);
            y += 12;
            for (int i = 0; i < shownUnlocks; i++)
            {
                Quest q = s.unlocked().get(i);
                boolean hover = live && hits.hover(px + 6, y - 1, px + pw - 6, y + 17);
                if (hover)
                {
                    g.fill(px + 6, y - 1, px + pw - 6, y + 17, 0x30FFFFFF);
                }
                g.renderItem(BookDraw.stack(q.icon()), px + 8, y);
                g.drawString(font, TextWrap.ellipsize(q.title(), pw - 40, font::width), px + 28, y + 4, WHITE, false);
                if (live)
                {
                    String id = q.id();
                    hits.add("u:" + id, px + 6, y - 1, px + pw - 6, y + 17, () ->
                    {
                        closeSummary();
                        open(id);
                    }, () -> List.of(Component.literal("Open " + q.title())));
                }
                y += 18;
            }
            if (s.unlocked().size() > shownUnlocks)
            {
                g.drawString(font, "and " + (s.unlocked().size() - shownUnlocks) + " more", px + 28, y, FAINT, false);
                y += 10;
            }
        }
        int by = py + ph - 24;
        int half = (pw - 20) / 2;
        String main = s.next() >= 0 ? "Next lesson" : "Continue";
        String mainTip = s.next() >= 0 ? "Open \"" + s.nextName() + "\" (Enter)" : "Open the next available quest (Enter)";
        panelButton(g, px + 8, by, half, main, live, this::summaryNext, mainTip);
        panelButton(g, px + pw - 8 - half, by, half, "Close", live, this::closeSummary, "Back to the book (Esc or Backspace)");
        g.pose().popPose();
    }

    private void panelButton(GuiGraphics g, int x, int y, int w, String label, boolean live, Runnable action, String tooltip)
    {
        boolean hover = live && hits.hover(x, y, x + w, y + 16);
        g.fill(x, y, x + w, y + 16, 0xFF000000);
        g.fill(x + 1, y + 1, x + w - 1, y + 15, hover ? 0xFF6A5A40 : 0xFF4A4036);
        g.drawCenteredString(font, label, x + w / 2, y + 4, WHITE);
        if (live)
        {
            hits.add("p:" + label, x, y, x + w, y + 16, () ->
            {
                QuestSounds.click();
                action.run();
            }, () -> List.of(Component.literal(tooltip)));
        }
    }

    private int text(GuiGraphics g, Component text, int x, int y, int w, int color)
    {
        for (FormattedCharSequence line : font.split(text, Math.max(10, w)))
        {
            g.drawString(font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    private void askTutor(Quest q)
    {
        String mod = QuestClient.graph().flatMap(g -> g.chapterOf(q.id())).map(Chapter::title).orElse("");
        String question = "/aitutor How do I do the quest \"" + q.title() + "\" (" + BookDraw.goalIds(q) + ") in " + mod + "? "
                + q.description().replace('\n', ' ');
        Minecraft.getInstance().setScreen(new ChatScreen(question.length() > 256 ? question.substring(0, 256) : question));
    }

    // ------------------------------------------------------------------ input

    private static boolean inside(double x, double y, int x0, int y0, int x1, int y1)
    {
        return x >= x0 && x < x1 && y >= y0 && y < y1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button)
    {
        now = Util.getMillis();
        if (summary != null)
        {
            Hits.Hit hit = hits.at(mouseX, mouseY);
            if (button == 0 && hit != null && hit.action() != null)
            {
                hit.action().run();
            }
            return true;
        }
        if (search != null && getFocused() == search && !search.isMouseOver(mouseX, mouseY))
        {
            setFocused(null);
        }
        if (super.mouseClicked(mouseX, mouseY, button))
        {
            return true;
        }
        if (button != 0)
        {
            return false;
        }
        boolean twice = clicks.click(mouseX, mouseY, now);
        if (twice && page == BookState.Page.LESSON && inside(mouseX, mouseY, cx0, pageTop, pathX1, bottom))
        {
            // Double-click: centre the path on the quest under the mouse, else on the selected one.
            String key = hits.keyAt(mouseX, mouseY);
            String quest = key != null && key.startsWith("q:") ? key.substring(2) : selectedQuest;
            if (quest != null)
            {
                scrollTo(quest, true);
            }
            return true;
        }
        Hits.Hit hit = hits.at(mouseX, mouseY);
        if (hit != null && hit.action() != null)
        {
            hit.action().run();
            return true;
        }
        if (page == BookState.Page.MAP && inside(mouseX, mouseY, cx0, pageTop, cx1, bottom))
        {
            if (twice)
            {
                map.centre(cx0, pageTop, cx1, bottom, mouseX, mouseY);
                return true;
            }
            map.startDrag(now);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button)
    {
        map.stopDrag(Util.getMillis());
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY)
    {
        if (page == BookState.Page.MAP && button == 0 && map.drag(dragX, dragY, Util.getMillis()))
        {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta)
    {
        if (summary != null)
        {
            return true;
        }
        double amount = -delta * WHEEL_STEP;
        if (inside(mouseX, mouseY, sx0, bodyTop, sx1, bottom - SIDE_BUTTONS))
        {
            sideScroll.wheel(amount);
            return true;
        }
        switch (page)
        {
            case CHAPTER ->
            {
                if (inside(mouseX, mouseY, cx0, bodyTop, cx1, bottom))
                {
                    pageScroll.wheel(amount);
                    return true;
                }
            }
            case LESSON ->
            {
                if (inside(mouseX, mouseY, cx0, pageTop, pathX1, bottom))
                {
                    pathScroll.wheel(amount);
                    return true;
                }
                if (inside(mouseX, mouseY, cardX0, pageTop, cx1, bottom))
                {
                    cardScroll.wheel(amount);
                    return true;
                }
            }
            case MAP ->
            {
                if (inside(mouseX, mouseY, cx0, pageTop, cx1, bottom))
                {
                    map.zoom(cx0, pageTop, cx1, mouseX, mouseY, delta);
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers)
    {
        now = Util.getMillis();
        if (summary != null)
        {
            switch (key)
            {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> summaryNext();
                case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_BACKSPACE -> closeSummary();
                default ->
                {
                    if (ClientKeys.OPEN_QUESTS.matches(key, scanCode))
                    {
                        onClose();
                    }
                }
            }
            return true;
        }
        boolean typing = search != null && search.isFocused();
        if (!typing)
        {
            if (key == GLFW.GLFW_KEY_BACKSPACE)
            {
                back();
                return true;
            }
            if (key == GLFW.GLFW_KEY_TAB && page != BookState.Page.MAP)
            {
                nextLesson((modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1);
                return true;
            }
            int step = switch (key)
            {
                case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_LEFT -> -1;
                case GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_RIGHT -> 1;
                default -> 0;
            };
            if (step != 0 && arrow(step))
            {
                return true;
            }
            if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && page == BookState.Page.CHAPTER && lessonFocus >= 0)
            {
                openLesson(lessonFocus);
                return true;
            }
            if (ClientKeys.OPEN_QUESTS.matches(key, scanCode))
            {
                onClose();
                return true;
            }
            if (ClientKeys.TOGGLE_OBJECTIVE.matches(key, scanCode))
            {
                BookMemory.toggleHud();
                rebuildWidgets();
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    /** Tab: the next lesson of the chapter (Shift+Tab the one before), wrapping; on a chapter page, the pointed or first lesson. */
    private void nextLesson(int delta)
    {
        Optional<Chapter> open = chapter();
        if (open.isEmpty())
        {
            return;
        }
        int count = BookIndex.lessons(open.get()).size();
        if (page == BookState.Page.CHAPTER)
        {
            openLesson(lessonFocus >= 0 ? Math.min(lessonFocus, count - 1) : delta > 0 ? 0 : count - 1);
        }
        else if (count > 1)
        {
            openLesson(KeyNav.cycle(lessonIndex, count, delta));
        }
    }

    /** An arrow key: the quest before or after along the lesson's path, or the lesson row on a chapter page. */
    private boolean arrow(int delta)
    {
        Optional<Chapter> open = chapter();
        if (open.isEmpty())
        {
            return false;
        }
        Chapter c = open.get();
        if (page == BookState.Page.LESSON)
        {
            List<String> order = KeyNav.pathOrder(LessonPath.of(BookIndex.quests(c, BookIndex.lesson(c, lessonIndex))));
            KeyNav.step(order, selectedQuest, delta).ifPresent(id ->
            {
                select(id);
                reveal(id);
            });
            return true;
        }
        if (page == BookState.Page.CHAPTER)
        {
            List<String> rows = new ArrayList<>();
            for (int i = 0; i < BookIndex.lessons(c).size(); i++)
            {
                rows.add(Integer.toString(i));
            }
            Optional<String> to = KeyNav.step(rows, lessonFocus < 0 ? null : Integer.toString(lessonFocus), delta);
            if (to.isPresent() && Integer.parseInt(to.get()) != lessonFocus)
            {
                lessonFocus = Integer.parseInt(to.get());
                QuestSounds.hover();
                revealLessonRow(lessonFocus);
            }
            return true;
        }
        return false;
    }

    /** Glides the chapter page so the lesson row shows. */
    private void revealLessonRow(int index)
    {
        if (index < 0 || index >= lessonRowTops.size())
        {
            return;
        }
        int rowTop = lessonRowTops.get(index);
        int view = bottom - bodyTop - 4;
        int scroll = pageScroll.value();
        if (rowTop < scroll)
        {
            pageScroll.glideTo(rowTop, now);
        }
        else if (rowTop + LESSON_ROW > scroll + view)
        {
            pageScroll.glideTo(rowTop + LESSON_ROW - view, now);
        }
    }

    @Override
    public void removed()
    {
        // Every quest available now counts as seen, except new ones no node has flashed for yet.
        QuestClient.graph().filter(g -> fresh != null).ifPresent(g ->
        {
            BookState state = BookMemory.state();
            BookMemory.update(state.withSeen(Unlocks.remember(state.seen(), Unlocks.available(g, QuestClient.progress()), fresh, flashed)));
        });
        BookMemory.save();
        super.removed();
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

    // ------------------------------------------------------------------ search

    private boolean matches(Chapter c)
    {
        String query = query();
        return query.isEmpty() || BookDraw.lower(c.title()).contains(query) || c.modId().contains(query)
                || c.quests().stream().anyMatch(this::matches);
    }

    private boolean matches(Quest q)
    {
        String query = query();
        if (query.isEmpty())
        {
            return true;
        }
        if (!query.equals(matchedQuery))
        {
            matched.clear();
            matchedQuery = query;
        }
        return matched.computeIfAbsent(q.id(), k -> BookDraw.lower(q.title()).contains(query) || q.target().id().contains(query)
                || BookDraw.lower(q.description()).contains(query));
    }

    private String query()
    {
        return BookDraw.lower(searchText.trim());
    }
}
