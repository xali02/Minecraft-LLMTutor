package com.mctutor.knowledge.guide;

import com.mctutor.knowledge.Bm25Index;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Mod guides: hand-written notes about installed mods, kept as markdown in one folder per mod id
 * ({@code <root>/<modid>/*.md}), searched with BM25.
 *
 * <p>A mod folder counts only when it has a {@code sources.md} listing the pages the notes were
 * written from; that file itself is not searched. Several roots can be given (the bundled guides,
 * then the user's config folder); a later root's file with the same mod and file name replaces the
 * earlier one. Free of Minecraft types so it can be tested in a plain JVM.
 */
public final class GuideLibrary
{
    public static final String SOURCES_FILE = "sources.md";

    /** A root's list of mods that were checked and deliberately left without a guide: {@code <modid> <reason>} per line. */
    public static final String SKIPPED_FILE = "skipped.txt";

    private final Map<String, List<GuideSection>> byMod;
    private final Map<String, String> skipped;
    private final Map<String, Tutorial> tutorials;
    /** The progression tutorial of a mod's guide folder (see {@link Tutorial}). */
    public static final String TUTORIAL_FILE = "tutorial.md";
    private final Bm25Index<GuideSection> index = new Bm25Index<>();

    private GuideLibrary(Map<String, List<GuideSection>> byMod, Map<String, String> skipped, Map<String, Tutorial> tutorials)
    {
        this.byMod = byMod;
        this.skipped = skipped;
        this.tutorials = tutorials;
        byMod.values().forEach(sections -> sections.forEach(s -> index.add(s, searchText(s))));
    }

    public static GuideLibrary empty()
    {
        return new GuideLibrary(Map.of(), Map.of(), Map.of());
    }

    /** Loads every mod folder under the roots; missing roots are skipped. */
    public static GuideLibrary load(List<Path> roots) throws IOException
    {
        Map<String, Map<String, List<GuideSection>>> files = new LinkedHashMap<>();
        Map<String, String> skipped = new LinkedHashMap<>();
        Map<String, Tutorial> tutorials = new LinkedHashMap<>();
        for (Path root : roots)
        {
            if (root == null || !Files.isDirectory(root))
            {
                continue;
            }
            Path skipFile = root.resolve(SKIPPED_FILE);
            if (Files.isRegularFile(skipFile))
            {
                for (String line : Files.readAllLines(skipFile, StandardCharsets.UTF_8))
                {
                    String trimmed = line.strip();
                    if (trimmed.isEmpty() || trimmed.startsWith("#"))
                    {
                        continue;
                    }
                    String[] parts = trimmed.split("\\s+", 2);
                    skipped.put(parts[0].toLowerCase(Locale.ROOT), parts.length > 1 ? parts[1] : "");
                }
            }
            try (Stream<Path> mods = Files.list(root))
            {
                for (Path modDir : mods.sorted().toList())
                {
                    if (!Files.isDirectory(modDir) || !Files.isRegularFile(modDir.resolve(SOURCES_FILE)))
                    {
                        continue;
                    }
                    String modId = folderName(modDir);
                    try (Stream<Path> guides = Files.list(modDir))
                    {
                        for (Path file : guides.sorted().toList())
                        {
                            String name = folderName(file);
                            if (!name.endsWith(".md") || name.equalsIgnoreCase(SOURCES_FILE))
                            {
                                continue;
                            }
                            String content = Files.readString(file, StandardCharsets.UTF_8);
                            files.computeIfAbsent(modId, k -> new LinkedHashMap<>()).put(name, GuideParser.parse(modId, name, content));
                            if (name.equalsIgnoreCase(TUTORIAL_FILE))
                            {
                                // A later root (the user's folder) replaces the bundled tutorial.
                                tutorials.put(modId, Tutorial.parse(modId, content));
                            }
                        }
                    }
                }
            }
        }
        Map<String, List<GuideSection>> byMod = new LinkedHashMap<>();
        files.forEach((mod, perFile) ->
        {
            List<GuideSection> all = new ArrayList<>();
            perFile.values().forEach(all::addAll);
            if (!all.isEmpty())
            {
                byMod.put(mod, List.copyOf(all));
            }
        });
        return new GuideLibrary(byMod, Map.copyOf(skipped), Map.copyOf(tutorials));
    }

    /** Mods listed in a root's {@value #SKIPPED_FILE}, with the reason given there. */
    public Map<String, String> skipped()
    {
        return skipped;
    }

    /** Mod ids that have at least one guide passage. */
    /** The progression tutorial of {@code modId}, or null when its guide folder has none. */
    public Tutorial tutorial(String modId)
    {
        return tutorials.get(modId);
    }

    /** Every loaded tutorial by mod id. */
    public Map<String, Tutorial> tutorials()
    {
        return tutorials;
    }

    public Set<String> mods()
    {
        return new TreeSet<>(byMod.keySet());
    }

    public List<GuideSection> sections(String modId)
    {
        return byMod.getOrDefault(modId.toLowerCase(Locale.ROOT), List.of());
    }

    public int size()
    {
        return index.size();
    }

    /**
     * Installed mods with no guide, ignoring the ones in {@code ignored} (minecraft, forge, this
     * mod...) and the ones listed as skipped.
     */
    public List<String> missing(Collection<String> installedMods, Set<String> ignored)
    {
        return installedMods.stream().map(m -> m.toLowerCase(Locale.ROOT))
                .filter(m -> !ignored.contains(m) && !byMod.containsKey(m) && !skipped.containsKey(m)).sorted().distinct().toList();
    }

    /** Best passages for a question, keeping only guides whose mod passes {@code installed}. */
    public List<GuideSection> search(String query, int limit, Predicate<String> installed)
    {
        List<GuideSection> out = new ArrayList<>();
        for (Bm25Index.Hit<GuideSection> hit : index.search(query, Math.max(limit * 4, limit)))
        {
            if (installed.test(hit.doc().modId()))
            {
                out.add(hit.doc());
                if (out.size() >= limit)
                {
                    break;
                }
            }
        }
        return out;
    }

    /** Search results rendered for a prompt, one per line, within {@code maxChars} in total. */
    public String promptBlock(String query, int limit, int maxChars, Predicate<String> installed)
    {
        StringBuilder out = new StringBuilder();
        int each = Math.max(120, maxChars / Math.max(1, limit));
        for (GuideSection section : search(query, limit, installed))
        {
            String line = section.render(each);
            if (out.length() + line.length() + 1 > maxChars)
            {
                break;
            }
            out.append(line).append('\n');
        }
        return out.toString().strip();
    }

    private static String searchText(GuideSection s)
    {
        // The mod id is searched with '_' and '-' split so "farmers delight" matches farmersdelight passages less well
        // than an exact name would; aliases carry the display and Chinese names.
        return s.modId() + " " + s.modId().replace('_', ' ') + " " + String.join(" ", s.aliases()) + " "
                + s.guide() + " " + s.heading() + " " + s.heading() + " " + s.text();
    }

    private static String folderName(Path path)
    {
        String name = path.getFileName().toString();
        return name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
    }
}
