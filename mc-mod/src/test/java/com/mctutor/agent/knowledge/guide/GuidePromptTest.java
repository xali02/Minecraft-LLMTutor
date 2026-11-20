package com.mctutor.agent.knowledge.guide;

import com.google.gson.JsonObject;
import com.mctutor.agent.memory.ChatProtocol;
import com.mctutor.agent.memory.CompanionMemory;
import com.mctutor.client.engine.tool.ModGuideTool;
import com.mctutor.client.engine.tool.ToolResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A mod question pulls the matching guide passage into the chat prompt and the tutor's guide tool. */
class GuidePromptTest
{
    private static GuideLibrary library(Path dir) throws IOException
    {
        Path mod = dir.resolve("tconstruct");
        Files.createDirectories(mod);
        Files.writeString(mod.resolve("sources.md"), "- https://slimeknights.github.io/docs/", StandardCharsets.UTF_8);
        Files.writeString(mod.resolve("smeltery.md"), """
                ---
                title: Tinkers' Construct: smeltery
                aliases: Tinkers' Construct, 匠魂
                ---
                ## Smeltery controller (冶炼炉控制器)
                Build a ring of seared bricks with the controller in a wall; fuel it with lava in a seared tank.

                ## Part builder
                Shapes wood and stone into tool parts using patterns.
                """, StandardCharsets.UTF_8);
        return GuideLibrary.load(List.of(dir));
    }

    @Test
    void chatPromptCarriesTheGuidePassage(@TempDir Path dir) throws IOException
    {
        GuideLibrary library = library(dir);
        String question = "how do I fuel the smeltery?";
        String guides = library.promptBlock(question, 3, 1500, mod -> true);
        var messages = ChatProtocol.build("Alex", "Steve", List.of("gather_blocks"), new CompanionMemory(),
                "companion at 0 64 0", question, guides);
        String user = messages.get(1).content();
        assertTrue(user.contains("Mod guides"), user);
        assertTrue(user.contains("[guide tconstruct: Tinkers' Construct: smeltery > Smeltery controller (冶炼炉控制器)]"), user);
        assertTrue(user.contains("lava in a seared tank"), user);

        // No guides, no section.
        String plain = ChatProtocol.build("Alex", "Steve", List.of(), new CompanionMemory(), "here", "hi").get(1).content();
        assertFalse(plain.contains("Mod guides"));
    }

    @Test
    void guideToolReturnsPassagesOrNotFound(@TempDir Path dir) throws IOException
    {
        GuideLibrary library = library(dir);
        ModGuideTool tool = new ModGuideTool(q -> library.search(q, 4, mod -> true));
        JsonObject args = new JsonObject();
        args.addProperty("query", "匠魂 冶炼炉");
        ToolResult hit = tool.execute(args);
        assertEquals(ToolResult.Status.OK, hit.status());
        assertEquals("guide:tconstruct", hit.source());
        assertTrue(hit.content().contains("seared bricks"));

        args.addProperty("query", "zzz unrelated");
        assertEquals(ToolResult.Status.NOT_FOUND, tool.execute(args).status());
        assertEquals(ToolResult.Status.INVALID_ARGUMENTS, tool.execute(new JsonObject()).status());
    }
}
