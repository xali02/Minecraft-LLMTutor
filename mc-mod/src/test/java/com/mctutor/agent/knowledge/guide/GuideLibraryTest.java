package com.mctutor.agent.knowledge.guide;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuideLibraryTest
{
    private static final String CREATE_GUIDE = """
            ---
            title: Create basics
            sources: https://wiki.createmod.net/, https://www.mcmod.cn/class/2021.html
            aliases: 机械动力, Create mod
            ---
            # ignored heading
            Intro text about rotational power.

            ## Mechanical Press
            The mechanical press (动力辊压机) flattens ingots into sheets when placed above a depot.

            ## Water Wheel
            A water wheel turns when water flows past its sides and supplies stress units.
            """;

    @Test
    void parsesFrontMatterAndSections()
    {
        List<GuideSection> sections = GuideParser.parse("create", "basics.md", CREATE_GUIDE);
        assertEquals(3, sections.size());
        assertEquals("Create basics", sections.get(0).guide());
        assertEquals("", sections.get(0).heading());
        assertEquals("Mechanical Press", sections.get(1).heading());
        assertEquals(List.of("https://wiki.createmod.net/", "https://www.mcmod.cn/class/2021.html"), sections.get(1).sources());
        assertEquals(List.of("机械动力", "Create mod"), sections.get(2).aliases());
        assertTrue(sections.get(1).render(400).startsWith("[guide create: Create basics > Mechanical Press] The mechanical press"));
    }

    @Test
    void splitsLongSectionsAtParagraphs()
    {
        String paragraph = "word ".repeat(120).strip();
        String body = "## Long\n" + paragraph + "\n\n" + paragraph + "\n\n" + paragraph + "\n";
        List<GuideSection> sections = GuideParser.parse("m", "long.md", body);
        assertEquals(3, sections.size());
        sections.forEach(s -> assertTrue(s.text().length() <= GuideParser.MAX_SECTION_CHARS));
    }

    @Test
    void loadsOnlyFoldersWithSourcesAndLaterRootsOverride(@TempDir Path dir) throws IOException
    {
        Path bundled = dir.resolve("bundled");
        Path user = dir.resolve("user");
        write(bundled.resolve("create/basics.md"), CREATE_GUIDE);
        write(bundled.resolve("create/sources.md"), "- https://wiki.createmod.net/");
        write(bundled.resolve("nosources/notes.md"), "## Thing\nshould not load");
        write(bundled.resolve("botania/sources.md"), "- https://botaniamod.net/");
        write(bundled.resolve("botania/flowers.md"), "## Endoflame\nThe endoflame burns fuel items to make mana.");
        write(user.resolve("botania/sources.md"), "- https://botaniamod.net/");
        write(user.resolve("botania/flowers.md"), "## Hydroangeas\nHydroangeas make mana from still water.");

        write(bundled.resolve(GuideLibrary.SKIPPED_FILE), "# libraries\nmantle  library, no player content\n\n");

        GuideLibrary library = GuideLibrary.load(List.of(bundled, user, dir.resolve("absent")));
        assertEquals(Set.of("botania", "create"), library.mods());
        assertEquals(1, library.sections("botania").size());
        assertEquals("Hydroangeas", library.sections("botania").get(0).heading());
        assertEquals("library, no player content", library.skipped().get("mantle"));
        assertEquals(List.of("nosources", "tconstruct"),
                library.missing(List.of("create", "botania", "minecraft", "nosources", "tconstruct", "mantle"), Set.of("minecraft")));
    }

    @Test
    void searchFindsPassagesForInstalledModsOnly(@TempDir Path dir) throws IOException
    {
        write(dir.resolve("create/basics.md"), CREATE_GUIDE);
        write(dir.resolve("create/sources.md"), "- https://wiki.createmod.net/");
        write(dir.resolve("botania/sources.md"), "- https://botaniamod.net/");
        write(dir.resolve("botania/flowers.md"), "## Endoflame\nThe endoflame burns fuel items to make mana for the mana spreader.");
        GuideLibrary library = GuideLibrary.load(List.of(dir));

        List<GuideSection> hits = library.search("how do I make iron sheets with a press", 2, mod -> true);
        assertEquals("Mechanical Press", hits.get(0).heading());
        // Chinese names come from aliases and inline text.
        assertEquals("create", library.search("机械动力 辊压机 怎么用", 1, mod -> true).get(0).modId());
        assertFalse(library.search("endoflame mana", 3, mod -> true).isEmpty());
        assertTrue(library.search("endoflame mana", 3, mod -> mod.equals("create")).isEmpty());

        String block = library.promptBlock("water wheel stress", 2, 300, mod -> true);
        assertTrue(block.startsWith("[guide create: Create basics > Water Wheel]"), block);
        assertTrue(block.length() <= 300);
    }

    private static void write(Path file, String content) throws IOException
    {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }
}
