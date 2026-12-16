package com.mctutor.client.screen;

import com.mctutor.MCTutorMod;
import com.mctutor.client.book.ContinueRule;
import com.mctutor.client.book.TextWrap;
import com.mctutor.client.quest.QuestClient;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Objects;
import java.util.Optional;

/**
 * The pinned objective: when the book's pin is on, the top left corner of the game screen shows
 * the quest "Continue" would open (its icon, title, chapter and what to do). Hidden with the F1
 * and F3 screens.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class QuestHud
{
    private static final int MAX_WIDTH = 200;
    private static int seenRevision = -1;
    private static String seenChapter;
    private static String seenWorld;
    private static Quest objective;
    private static String detail = "";

    private QuestHud()
    {
    }

    @SubscribeEvent
    public static void onRegisterOverlays(RegisterGuiOverlaysEvent event)
    {
        event.registerAboveAll("objective", QuestHud::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height)
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.options.renderDebug || !BookMemory.hud())
        {
            return;
        }
        Optional<QuestGraph> graph = QuestClient.graph();
        if (graph.isEmpty())
        {
            return;
        }
        refresh(graph.get());
        Font font = mc.font;
        int x = 4;
        int y = 4;
        if (objective == null)
        {
            String text = "Quest book: nothing available right now";
            g.fill(x - 2, y - 2, x + font.width(text) + 3, y + 10, 0x90000000);
            g.drawString(font, text, x + 1, y, 0xA8A090);
            return;
        }
        String title = TextWrap.ellipsize(objective.title(), MAX_WIDTH, font::width);
        String sub = TextWrap.ellipsize(detail, MAX_WIDTH, font::width);
        int w = 20 + Math.max(font.width(title), font.width(sub)) + 3;
        g.fill(x - 2, y - 2, x + w, y + 19, 0x90000000);
        g.renderItem(BookDraw.stack(objective.icon()), x, y);
        g.drawString(font, title, x + 20, y, 0xFFFFFF);
        g.drawString(font, sub, x + 20, y + 10, 0xA8A090);
    }

    /** Finds the objective again when the graph, the progress, the world or the book's chapter changed. */
    private static void refresh(QuestGraph graph)
    {
        String chapter = BookMemory.state().chapter();
        String world = QuestClient.worldKey();
        if (seenRevision == QuestClient.revision() && Objects.equals(seenChapter, chapter) && Objects.equals(seenWorld, world))
        {
            return;
        }
        seenRevision = QuestClient.revision();
        seenChapter = chapter;
        seenWorld = world;
        Optional<ContinueRule.Target> next = ContinueRule.next(graph, QuestClient.progress(), chapter);
        objective = next.flatMap(t -> graph.quest(t.questId())).orElse(null);
        String where = next.flatMap(t -> graph.chapter(t.chapterId())).map(Chapter::title).orElse("");
        detail = objective == null ? "" : where + " · " + BookDraw.goal(objective);
    }
}
