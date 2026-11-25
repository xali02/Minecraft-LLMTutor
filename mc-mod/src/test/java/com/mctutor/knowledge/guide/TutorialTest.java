package com.mctutor.knowledge.guide;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TutorialTest
{
    static final String TEXT = """
            ---
            title: Gears: progression tutorial
            sources: https://example.org/gears
            ---
            ## First materials
            Everything starts with alloy.
            Then shafts carry rotation.

            - `gears:alloy`: Craft iron and sticks into alloy.
            - `gears:shaft` — one alloy makes a shaft.
            * `gears:cog`
            Prose after the steps is not part of the intro.

            ## Empty stage
            No steps here, so the stage is dropped.

            ## Pressing
            - `gears:press`: The press needs a casing, shaft and cog.
            - `gears:plate`: Press iron into plates.
            """;

    @Test
    void stagesStepsNotesAndIntros()
    {
        Tutorial tutorial = Tutorial.parse("gears", TEXT);
        assertEquals(2, tutorial.stages().size(), tutorial.toString());
        Tutorial.Stage first = tutorial.stages().get(0);
        assertEquals("First materials", first.name());
        assertEquals("Everything starts with alloy. Then shafts carry rotation.", first.intro());
        assertEquals(List.of("gears:alloy", "gears:shaft", "gears:cog"), first.steps().stream().map(Tutorial.Step::item).toList());
        assertEquals("Craft iron and sticks into alloy.", first.steps().get(0).note());
        assertEquals("one alloy makes a shaft.", first.steps().get(1).note());
        assertEquals("", first.steps().get(2).note());
        assertEquals("Pressing", tutorial.stages().get(1).name());
        assertEquals(5, tutorial.steps().size());
    }

    @Test
    void libraryKeepsTheTutorialAndIndexesItAsPassages(@TempDir Path root) throws IOException
    {
        Path gears = Files.createDirectories(root.resolve("gears"));
        Files.writeString(gears.resolve("sources.md"), "- https://example.org/gears\n");
        Files.writeString(gears.resolve("tutorial.md"), TEXT);
        Path other = Files.createDirectories(root.resolve("other"));
        Files.writeString(other.resolve("sources.md"), "- https://example.org/other\n");
        Files.writeString(other.resolve("notes.md"), "## Notes\nNothing to see.\n");
        GuideLibrary library = GuideLibrary.load(List.of(root));
        assertEquals(5, library.tutorial("gears").steps().size());
        assertNull(library.tutorial("other"));
        assertTrue(library.search("press iron into plates", 3, m -> true).stream().anyMatch(s -> s.modId().equals("gears")));
    }
}
