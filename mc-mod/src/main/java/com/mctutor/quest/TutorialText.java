package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.RecipeRecord;
import com.mctutor.knowledge.guide.GuideSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Offline tutorial text for skeleton quests, in the order a quest book reads:
 * <ol>
 * <li>the lead: the advancement's own description, or the dimension or boss line;</li>
 * <li>{@code How:} what makes the quest's item: the station and the ingredients by name
 * ("Make it in a Mechanical Press from Iron Ingots");</li>
 * <li>{@code Guide:} sentences from the mod guide passage (BM25 retrieval over the guides
 * written from each mod's wiki) that names the quest's subject;</li>
 * <li>{@code Next:} the quests of the chapter that need this one, or, for a last step, what
 * the item goes into.</li>
 * </ol>
 * Section intros and the chapter summary come from the guide passages that best match the
 * section's name and quests.
 */
public final class TutorialText
{
    static final int NEXT_NAMES = 4;
    static final int USE_NAMES = 3;
    static final int INTRO_CHARS = 320;
    static final int INTRO_PASSAGES = 4;

    private final SkeletonBuilder builder;
    private final Map<String, String> names;

    public TutorialText(SkeletonBuilder builder)
    {
        this.builder = builder;
        this.names = MilestoneRanker.itemNames(builder.inputs());
    }

    /** {@code quests} of {@code modId} with their tutorial descriptions and guide sources. */
    public List<Quest> write(String modId, List<Quest> quests, Map<String, String> leads)
    {
        Map<String, List<Quest>> dependents = new LinkedHashMap<>();
        for (Quest q : quests)
        {
            for (String pre : q.prerequisites())
            {
                dependents.computeIfAbsent(pre, k -> new ArrayList<>()).add(q);
            }
        }
        List<Quest> out = new ArrayList<>();
        for (Quest q : quests)
        {
            List<String> lines = new ArrayList<>();
            String lead = leads.getOrDefault(q.id(), "");
            if (!lead.isBlank())
            {
                lines.add(lead.trim());
            }
            String item = item(q);
            if (item != null)
            {
                String how = how(item);
                if (how != null)
                {
                    lines.add("How: " + how);
                }
            }
            List<String> sources = new ArrayList<>(q.sources());
            List<String> aliases = q.kind() == QuestKind.ADVANCEMENT ? aliases(modId, q, lead) : List.of();
            GuideHowTo.Note note = GuideHowTo.find(builder.guides(), modId, q, aliases);
            if (note != null)
            {
                lines.add("Guide: " + note.text());
                note.sources().stream().filter(s -> !sources.contains(s)).forEach(sources::add);
            }
            String next = next(q, dependents.getOrDefault(q.id(), List.of()), item);
            if (next != null)
            {
                lines.add("Next: " + next);
            }
            out.add(q.withText(q.title(), String.join("\n", lines), sources));
        }
        return out;
    }

    /**
     * Other names of an advancement's subject for the guide search: the item it shows and the
     * mod's items its description names ("launched by a Weighted Ejector").
     */
    private List<String> aliases(String modId, Quest q, String lead)
    {
        List<String> out = new ArrayList<>();
        out.add(name(q.icon()));
        String text = lead.toLowerCase(java.util.Locale.ROOT);
        for (PackInputs.ItemInfo info : builder.inputs().items())
        {
            String n = info.name().toLowerCase(java.util.Locale.ROOT);
            if (info.modId().equals(modId) && n.length() >= 5 && text.contains(n) && !out.contains(info.name()))
            {
                out.add(info.name());
            }
        }
        return out;
    }

    /** The item a quest is about: its target, or the item an advancement shows when the mod makes it. */
    private String item(Quest q)
    {
        if (q.kind().targetsItem())
        {
            return q.target().id();
        }
        if (q.kind() == QuestKind.ADVANCEMENT && !builder.stats().producing(q.icon()).isEmpty()
                && !builder.ubiquitous(q.icon()))
        {
            return q.icon();
        }
        return null;
    }

    /** "Craft it from A, B and C." or "Make it in a Mechanical Press from Iron Ingots."; null for an advancement with no recipe. */
    String how(String itemId)
    {
        List<RecipeRecord> recipes = builder.stats().producing(itemId);
        if (recipes.isEmpty())
        {
            return "No recipe makes " + name(itemId) + ": find, mine, loot or trade for it.";
        }
        RecipeRecord recipe = recipes.stream().filter(r -> r.type().equals("minecraft:crafting")).findFirst()
                .orElse(recipes.get(0));
        List<String> parts = new ArrayList<>();
        for (IngredientRef ingredient : recipe.ingredients())
        {
            String part = ingredient.isItem() ? name(ingredient.id()) : tagName(ingredient.id());
            // Say where a machine-made part comes from: "any Copper Plates (made in a Mechanical Press)".
            List<String> members = ingredient.isItem() ? List.of(ingredient.id()) : builder.stats().tagMembers(ingredient.id());
            List<String> made = members.isEmpty() ? List.of() : builder.stationsFor(members.get(0));
            if (!made.isEmpty() && members.stream().allMatch(m -> !builder.stationsFor(m).isEmpty()
                    && PackInputs.namespace(m).equals(PackInputs.namespace(itemId))))
            {
                part = part + " (made in a " + list(made.stream().map(this::name).toList()) + ")";
            }
            if (!part.isBlank() && !parts.contains(part))
            {
                parts.add(part);
            }
        }
        String from = parts.isEmpty() ? "" : " from " + list(parts);
        String subject = name(itemId);
        if (recipe.type().equals("minecraft:crafting"))
        {
            return "Craft " + subject + from + ".";
        }
        List<String> stations = builder.stations().of(recipe.type()).stream().filter(s -> !s.equals(itemId)).toList();
        String process = MilestoneRanker.titleCase(PackInputs.path(recipe.type()).replace("_recipe", ""));
        if (stations.isEmpty())
        {
            return "Make " + subject + " by " + process.toLowerCase(java.util.Locale.ROOT) + from + ".";
        }
        return "Make " + subject + " in a " + list(stations.stream().map(this::name).toList()) + " (" + process + ")" + from + ".";
    }

    /** The quests that need this one, or what the item goes into; null when neither. */
    String next(Quest q, List<Quest> dependents, String item)
    {
        if (!dependents.isEmpty())
        {
            List<String> titles = dependents.stream().map(Quest::title).distinct().toList();
            String shown = list(titles.subList(0, Math.min(NEXT_NAMES, titles.size())));
            int rest = titles.size() - Math.min(NEXT_NAMES, titles.size());
            return "this unlocks " + shown + (rest > 0 ? " and " + rest + " more" : "") + ".";
        }
        if (item == null)
        {
            return null;
        }
        String mod = PackInputs.namespace(item);
        List<String> uses = new ArrayList<>();
        Set<String> families = new HashSet<>();
        List<String> made = new ArrayList<>(builder.stats().madeFrom(item));
        made.sort(java.util.Comparator.comparing((String m) -> !PackInputs.namespace(m).equals(mod)));
        for (String result : made)
        {
            String family = MilestoneRanker.variantKey(result);
            if (MilestoneRanker.decorative(result) || family.equals(MilestoneRanker.variantKey(item)) || recoloured(item, result)
                    || !families.add(family))
            {
                continue;
            }
            uses.add(name(result));
            if (uses.size() == USE_NAMES)
            {
                break;
            }
        }
        return uses.isEmpty() ? null : "use it to make " + list(uses) + ".";
    }

    /** A dyed copy of the item (a black valve handle from a copper one) is not a use worth naming. */
    static boolean recoloured(String item, String result)
    {
        String[] a = PackInputs.path(item).split("_");
        String[] b = PackInputs.path(result).split("_");
        String bare = PackInputs.path(MilestoneRanker.variantKey(result));
        return a[a.length - 1].equals(b[b.length - 1]) && !bare.equals(PackInputs.path(result));
    }

    /** Intros for {@code sections} from the guide passages that best match each one; a passage is used once. */
    public List<Chapter.Section> intros(String modId, List<Chapter.Section> sections, List<Quest> quests)
    {
        Map<String, Quest> byId = new HashMap<>();
        quests.forEach(q -> byId.put(q.id(), q));
        Set<String> used = new HashSet<>();
        List<Chapter.Section> out = new ArrayList<>();
        for (Chapter.Section section : sections)
        {
            StringBuilder query = new StringBuilder(section.name().equals(Chapter.MORE) ? "" : section.name());
            section.quests().stream().limit(8).map(byId::get).filter(java.util.Objects::nonNull)
                    .forEach(q -> query.append(' ').append(q.title()));
            String intro = passage(modId, query.toString(), used);
            out.add(section.withIntro(intro == null ? "" : intro));
        }
        return out;
    }

    /** The chapter summary: the guide's overview of the mod, then the quest count. */
    public String summary(String modId, String name, List<Quest> quests, int sections)
    {
        String overview = passage(modId, name + " getting started basics overview", new HashSet<>());
        String count = quests.size() + " quests" + (sections > 1 ? " in " + sections + " sections" : "")
                + ", each after the quests whose items, machines or advancements it needs.";
        return overview == null ? name + ": " + count : overview + "\n" + count;
    }

    private String passage(String modId, String query, Set<String> used)
    {
        if (query.isBlank())
        {
            return null;
        }
        for (GuideSection hit : builder.guides().search(modId, query, INTRO_PASSAGES))
        {
            String key = hit.guide() + ">" + hit.heading() + ">" + hit.text().hashCode();
            if (used.add(key))
            {
                return opening(hit.text());
            }
        }
        return null;
    }

    /** The first sentences of a passage, up to {@link #INTRO_CHARS}. */
    static String opening(String text)
    {
        String flat = text.replaceAll("(?m)^#+\\s.*$", " ").replaceAll("\\s+", " ").trim();
        String[] sentences = flat.split("(?<=[.!?。！？])\\s*");
        StringBuilder out = new StringBuilder();
        for (String sentence : sentences)
        {
            if (out.length() > 0 && out.length() + sentence.length() + 1 > INTRO_CHARS)
            {
                break;
            }
            out.append(out.length() == 0 ? "" : " ").append(sentence.trim());
        }
        String result = out.toString();
        return result.length() > INTRO_CHARS ? result.substring(0, INTRO_CHARS - 1) + "…" : result;
    }

    private String name(String itemId)
    {
        return names.getOrDefault(itemId, MilestoneRanker.titleCase(PackInputs.path(itemId)));
    }

    /** "forge:plates/copper" reads "any Copper Plates"; "minecraft:planks" reads "any Planks". */
    static String tagName(String tagId)
    {
        String[] parts = PackInputs.path(tagId).split("/");
        List<String> words = new ArrayList<>();
        for (int i = parts.length - 1; i >= 0; i--)
        {
            words.add(MilestoneRanker.titleCase(parts[i]));
        }
        return "any " + String.join(" ", words);
    }

    static String list(List<String> items)
    {
        if (items.size() <= 1)
        {
            return items.isEmpty() ? "" : items.get(0);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + " and " + items.get(items.size() - 1);
    }
}
