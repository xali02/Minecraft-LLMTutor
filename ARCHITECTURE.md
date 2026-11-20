# Architecture

Everything runs inside the Forge mod in `mc-mod/`, on the client. The quest
graph is built from what the client can see; in single player the full
advancement tree is read from the integrated server.

## Packages (`mc-mod/src/main/java/com/mctutor/`)

| Package | Responsibility |
|---|---|
| `quest` | The quest graph and its generation, with no client classes (GameTests use it on the server) |
| `client/quest` | `QuestClient` (join trigger, background builds, progress), `ProgressTracker`, `QuestWriter` (LLM pass), `QuestToast`, `JeiBridge` |
| `client/screen` | `QuestScreen`: pack map, chapter view, detail panel |
| `client` | `ClientKeys`: the K key binding and the inventory button |
| `client/command` | `/aitutor` (questions, `quests rebuild [modid]`), `/mctutor export\|query`, `/mctutordebug` |
| `client/context` | Game context collection: inventory, position, mods, `ModpackFingerprint`, `AdvancementCollector`, `ActivityRecorder` |
| `client/knowledge` | Knowledge pack export (recipes, tags, advancement tree), `KnowledgeIndex`, `RecipeChain` |
| `client/engine` | `DeepSeekClient`, `EngineConfig`, `ToolLoop`, `AnswerService`, `TutorEngine` (entry for `/aitutor`), lookup tools |
| `knowledge` | `Bm25Index`, `ModKnowledgeBase`, `ModCapabilities` (registry profile of a mod) |
| `knowledge/guide` | Mod guides: `GuideParser`, `GuideLibrary` (folders, BM25 search), `ModGuides` (bundled and config folders, installed-mod filter) |
| `gametest` | In-world GameTests |

## Quest graph (`quest`)

`QuestGraph { fingerprint, generatedAt, mods, chapters[], modEdges[] }`;
`Chapter { modId, title, summary, icon, position, quests[], author }`;
`Quest { id, title, description, icon, kind, target, prerequisites[], sources[] }`;
`ModEdge { from, to, kind, weight, reason }`. A quest id is
`<modid>:<kind>/<target id>`, so the same milestone has the same id after a
rebuild. Kinds: `OBTAIN_ITEM` (with a count), `CRAFT_ITEM`, `VISIT_DIMENSION`,
`ADVANCEMENT`, `USE_BLOCK`, `KILL_ENTITY`, `READ` (ticked off by hand).
`QuestStore` and `ProgressStore` read and write the JSON files.

### Step A: offline skeleton

`LivePackInputs` reads the mod list (with mandatory mods.toml dependencies),
items, recipes (`RecipeExporter`), tags, advancements, dimensions and bosses
(the `forge:bosses` tag, or monsters with at least 150 health) into
`PackInputs`. `SkeletonBuilder` then:

- picks content mods: not Minecraft, Forge or MCTutor, not in
  `mod_guides/skipped.txt`, and with at least 3 items, a dimension or a boss;
- links mods (`ModEdges`): a declared dependency is `ADDON_OF`; recipes of one
  mod that take another's items (at least 2) are `REQUIRES`; at least 2
  uncommon tags both mods' recipes use are `SHARES_MATERIALS`. One edge per
  pair, strongest kind first, at most 3 edges leaving a mod;
- ranks milestones (`MilestoneRanker`): dimensions, bosses and up to 5
  advancements (challenges last), then items by reach, the number of the mod's
  recipes using the item times the share of all its uses that are in this mod.
  Ingots and plates that every mod uses sink; machines (blocks with a block
  entity) and end products built from crafted parts get a bonus. Stonecutter
  and shape variants (stairs, slabs, walls...) and recolouring recipes do not
  count, colour variants fold together, and at most 2 items share a first or
  last word. Up to 16 milestones per chapter;
- links prerequisites: quest B needs quest A when A's item is in B's
  `RecipeChain`, and an advancement needs its nearest picked ancestor.
  `PrerequisiteGraph` breaks cycles and removes links implied by others
  (transitive reduction);
- places chapters on the map (`MapLayout`): a mod sits right of the mods it
  builds on; a chapter with a saved position keeps it.

### Step B: LLM pass

`ChapterWriter` sends the mod's candidates, its skeleton order and up to four
guide passages (BM25, that mod only) and asks for 8 to 20 milestones as JSON.
`QuestValidator` checks every target, icon and prerequisite against the
registries and the world's dimensions and advancements. Unknown ids are
dropped and listed back to the model for up to two correction rounds; with
fewer than 8 valid quests the skeleton chapter stays. `QuestWriter` runs this
on a background thread for every chapter still marked `skeleton`, one mod at a
time, saving after each, so a large pack is written across sessions while the
player plays.

### Triggers

`QuestClient` waits for the first recipe sync after login, then loads the
graph saved for the current fingerprint. Without one it updates the most
recent graph (`QuestUpdater`: only added, removed or updated mods' chapters
and the edges touching them), or builds the whole graph when none exists. The
pack is read on the main thread; building and saving run on a worker thread
behind a progress toast.

## Progress

`ProgressTracker` checks once a second: inventory counts (`OBTAIN_ITEM`),
`AdvancementCollector` (`ADVANCEMENT`), the current dimension and dimension
changes (`VISIT_DIMENSION`), and crafted items, used blocks and killed
creatures from `ActivityRecorder` and the client crafting event
(`CRAFT_ITEM`, `USE_BLOCK`, `KILL_ENTITY`). `ProgressEvaluator` decides what
completed; a quest is available once its prerequisites are done.

## Mod guides

Guides are markdown notes in `mc-mod/src/main/resources/mod_guides/<modid>/`,
bundled in the jar, plus `config/mctutor/mod_guides/<modid>/` for the user's
own (a file there replaces a bundled file of the same name). A folder is
loaded only if it has a `sources.md`. Each file may start with front matter
(`title`, `sources`, `aliases`); the body is cut into passages at `## `
headings and at paragraph breaks past 900 characters. The BM25 tokenizer
splits Han text into bigrams, so Chinese questions match.

`mod_guides/skipped.txt` lists loaded mods left without a guide (libraries).
The `everyLoadedModHasAGuideOrIsSkipped` GameTest fails for any other loaded
mod without a guide.
