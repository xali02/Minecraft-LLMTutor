package com.mctutor.quest;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * The tutorial pass for one mod, with its cache: a plan saved for the mod's current version and
 * guide is used again without a model call; otherwise {@link TutorialWriter} writes one (when a
 * model is given) and an accepted plan is saved. The chapter falls back to the skeleton whenever
 * no plan validates. The in-game writer and the live trial both run this.
 */
public final class TutorialPass
{
    /**
     * @param chapter   the chapter to use: generated, or the skeleton
     * @param fromCache whether a saved plan gave it
     * @param result    the writer's result when the model was asked, else null
     * @param quality   the chapter's quality numbers
     */
    public record Outcome(Chapter chapter, boolean fromCache, TutorialWriter.Result result, ChapterQuality quality)
    {
        public boolean generated()
        {
            return Chapter.LLM.equals(chapter.author());
        }
    }

    private TutorialPass()
    {
    }

    /** The cache key of {@code modId}: its version, its guide passages and the pass format. */
    public static String key(SkeletonBuilder builder, String modId)
    {
        String version = builder.inputs().mods().stream().filter(m -> m.id().equals(modId)).map(PackInputs.ModInfo::version)
                .findFirst().orElse("");
        return TutorialCache.key(version, builder.guides().all(modId));
    }

    /** Whether a plan is saved for {@code modId}'s current key. */
    public static boolean cached(SkeletonBuilder builder, String modId, TutorialCache cache)
    {
        return cache.load(modId, key(builder, modId)).isPresent();
    }

    /**
     * @param llm the model, or null to use only a saved plan
     */
    public static Outcome run(SkeletonBuilder builder, String modId, Chapter skeleton, TutorialCache cache,
                              TutorialWriter.Documents documents, QuestValidator.Registry registry, TutorialWriter.Llm llm)
            throws IOException
    {
        String key = key(builder, modId);
        Optional<TutorialPlan> saved = cache.load(modId, key);
        if (saved.isPresent())
        {
            Chapter chapter = TutorialWriter.fromPlan(builder, modId, skeleton, saved.get(), registry);
            if (chapter != null)
            {
                return new Outcome(chapter, true, null, ChapterQuality.of(chapter, builder, registry));
            }
        }
        if (llm == null)
        {
            return new Outcome(skeleton, false, null, ChapterQuality.of(skeleton, builder, registry));
        }
        TutorialWriter.Result result = TutorialWriter.write(builder, modId, skeleton, documents, registry, llm);
        if (result.accepted())
        {
            cache.save(modId, key, result.plan());
        }
        return new Outcome(result.chapter(), false, result, ChapterQuality.of(result.chapter(), builder, registry));
    }

    /** A one-line account of an outcome for the log. */
    public static String describe(Outcome outcome)
    {
        TutorialWriter.Result r = outcome.result();
        String how = outcome.fromCache() ? "saved plan" : r == null ? "skeleton (no model)"
                : r.accepted() ? "generated in " + r.calls() + " calls" + (r.repaired() ? ", steps at fault dropped" : "")
                : "skeleton kept after " + r.calls() + " calls";
        List<String> problems = r == null ? List.of() : r.finalProblems();
        return outcome.quality().line() + " | " + how + (problems.isEmpty() ? "" : " | last answer had " + problems.size()
                + " problems");
    }
}
