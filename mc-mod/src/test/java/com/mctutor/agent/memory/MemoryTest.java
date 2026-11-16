package com.mctutor.agent.memory;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryTest
{
    @Test
    void extractsNameLikesRulesAndNotesInEnglishAndChinese()
    {
        List<FactExtractor.Extracted> en = FactExtractor.extract(
                "Hi, my name is Steve. I really like blue wool, and don't mine near my house. Remember that the portal is east.");
        assertTrue(en.contains(new FactExtractor.Extracted("user.name", "The user's name is Steve.")), en.toString());
        assertTrue(en.stream().anyMatch(f -> f.key().equals("likes.blue_wool")), en.toString());
        assertTrue(en.stream().anyMatch(f -> f.text().equals("Standing instruction: don't mine near my house.")), en.toString());
        assertTrue(en.stream().anyMatch(f -> f.text().equals("the portal is east.")), en.toString());

        List<FactExtractor.Extracted> zh = FactExtractor.extract("我叫小明，我最喜欢钻石剑。记住我的家在河边");
        assertTrue(zh.contains(new FactExtractor.Extracted("user.name", "The user's name is 小明.")), zh.toString());
        assertTrue(zh.stream().anyMatch(f -> f.text().equals("The user likes 钻石剑.")), zh.toString());
        assertTrue(zh.stream().anyMatch(f -> f.text().startsWith("我的家在河边")), zh.toString());
    }

    @Test
    void dislikeIsNotAlsoAStandingInstruction()
    {
        List<FactExtractor.Extracted> facts = FactExtractor.extract("I don't like spiders");
        assertEquals(1, facts.size(), facts.toString());
        assertEquals("dislikes.spiders", facts.get(0).key());
    }

    @Test
    void sameKeyUpdatesInsteadOfDuplicating()
    {
        CompanionMemory memory = new CompanionMemory();
        assertTrue(memory.remember("user.name", "The user's name is Steve.", 1));
        assertTrue(memory.remember("User.Name", "The user's name is Alex.", 2));
        assertEquals(1, memory.facts().size());
        assertEquals("The user's name is Alex.", memory.facts().get(0).text);
        assertFalse(memory.remember("user.name", "The user's name is Alex.", 3));
    }

    @Test
    void evictsLeastReinforcedFactWhenFull()
    {
        CompanionMemory memory = new CompanionMemory();
        memory.remember("keep", "important", 0);
        memory.remember("keep", "important", 1);
        for (int i = 0; i < CompanionMemory.MAX_FACTS + 5; i++)
        {
            memory.remember("f" + i, "fact " + i, 10 + i);
        }
        assertEquals(CompanionMemory.MAX_FACTS, memory.facts().size());
        assertTrue(memory.facts().stream().anyMatch(f -> f.key.equals("keep")));
        assertTrue(memory.facts().stream().noneMatch(f -> f.key.equals("f0")));
    }

    @Test
    void jsonRoundTripKeepsEverything()
    {
        CompanionMemory memory = new CompanionMemory();
        memory.remember("user.name", "The user's name is Steve.", 5);
        memory.setSummary("Steve asked for a house; it was built.");
        memory.addTurn("user", "hello", 6);
        memory.setPlace("home", new CompanionMemory.Place("minecraft:overworld", 10, 64, -3, "the user's home"));
        memory.addEvent("COMPLETED: build house_5x5x3");
        memory.count("tasks completed", 2);
        CompanionMemory back = CompanionMemory.fromJson(memory.toJson());
        assertEquals(memory.promptBlock(5000), back.promptBlock(5000));
        assertEquals(1, back.recent().size());
        assertEquals(64, back.places().get("home").y());
    }

    @Test
    void promptBlockIsBoundedAndCompactionKeepsNewestTurns()
    {
        CompanionMemory memory = new CompanionMemory();
        for (int i = 0; i < 30; i++)
        {
            memory.remember("f" + i, "a fairly long fact number " + i + " about the user and the world", i);
            memory.addTurn(i % 2 == 0 ? "user" : "companion", "line " + i, i);
        }
        assertTrue(memory.promptBlock(600).length() <= 603);
        assertTrue(memory.needsCompaction());
        List<CompanionMemory.Turn> old = memory.takeOldTurns();
        assertEquals(26, old.size());
        assertEquals(List.of("line 26", "line 27", "line 28", "line 29"), memory.recent().stream().map(CompanionMemory.Turn::text).toList());
    }

    @Test
    void parsesModelReplyAndFallsBackToPlainText()
    {
        ChatProtocol.Reply reply = ChatProtocol.parse("```json\n{\"reply\": \"Sure, Steve!\", \"goal\": \"collect 10 oak logs\", "
                + "\"remember\": [{\"key\": \"user.wants_wood\", \"text\": \"Steve needs wood for a roof.\"}], \"forget\": []}\n```");
        assertEquals("Sure, Steve!", reply.reply());
        assertEquals("collect 10 oak logs", reply.goal());
        assertEquals("user.wants_wood", reply.remember().get(0).key());

        ChatProtocol.Reply chat = ChatProtocol.parse("{\"reply\": \"Hi!\", \"goal\": null, \"remember\": []}");
        assertNull(chat.goal());

        ChatProtocol.Reply plain = ChatProtocol.parse("Hello there");
        assertEquals("Hello there", plain.reply());
        assertNull(plain.goal());
    }

    @Test
    void promptCarriesMemoryAndRecentTurnsButNotTheWholeHistory()
    {
        CompanionMemory memory = new CompanionMemory();
        memory.remember("user.name", "The user's name is Steve.", 1);
        memory.addTurn("user", "build me a house", 2);
        var messages = ChatProtocol.build("Alex", "Steve", List.of("gather_blocks", "craft_item"), memory, "companion at 0 64 0", "thanks!");
        String user = messages.get(1).content();
        assertTrue(user.contains("The user's name is Steve."));
        assertTrue(user.contains("Steve: build me a house"));
        assertTrue(user.endsWith("Steve says: thanks!"));
        assertTrue(messages.get(0).content().contains("gather_blocks, craft_item"));
    }
}
