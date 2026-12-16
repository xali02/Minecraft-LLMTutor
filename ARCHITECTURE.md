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
| `knowledge` | `Bm25Index`, `ModKnowledgeBase` (one document per item, block, creature and mod, from the registries and recipes of the client or server level), `ModCapabilities` (registry profile of a mod) |
| `knowledge/guide` | Mod guides: `GuideParser`, `GuideLibrary` (folders, BM25 search, tutorials), `Tutorial` (progression tutorial of a guide folder), `ModGuides` (bundled and config folders, installed-mod filter) |
| `gametest` | In-world GameTests |

## Quest graph (`quest`)

`QuestGraph { fingerprint, generatedAt, mods, chapters[], modEdges[], questLinks[] }`;
`Chapter { modId, title, summary, icon, position, quests[], author, sections[] }`;
`Section { name, quests[], intro, goal }`;
`Quest { id, title, description, icon, kind, target, prerequisites[], sources[], role, tasks[], pattern }`;
`QuestTarget { id, count, with }`;
`ModEdge { from, to, kind, weight, reason }`;
`QuestLink { quest, needs, reason }`. A quest id is
`<modid>:<kind>/<target id>` (`<with>@<block>` for an item used on a block), so
the same milestone has the same id after a rebuild. Kinds:

| Kind | Done when |
|---|---|
| `OBTAIN_ITEM` | the inventory holds `count` of the item |
| `CRAFT_ITEM` | the item is crafted |
| `VISIT_DIMENSION` | the player enters the dimension |
| `ADVANCEMENT` | the advancement is earned |
| `USE_BLOCK` | the block is right-clicked |
| `KILL_ENTITY` | the creature is killed |
| `READ` | ticked off by hand |
| `PLACE_BLOCK` | the block is placed |
| `BUILD` | the quest's `BuildPattern` stands in the world: the centre block (the target) with the given block-state properties, and each neighbour block touching it on its side (`ANY`, `ABOVE`, `BELOW`, `HORIZONTAL`) |
| `INTERACT` | the item `with` is used on the block, or with no item, the block's screen is opened |
| `CHECKLIST` | every `SubTask` (a check of any other kind) is done; tasks can finish at different times |

`QuestRole` is `CORE`, `SIDE` or `REFERENCE` (the default for `READ`, else
`CORE`). Only a core prerequisite locks a quest. A graph file written before
roles existed reads with the default roles. `QuestStore` and `ProgressStore`
read and write the JSON files.

### Typed tutorials (`TutorialPlan`)

`TutorialPlan { mod, lessons[] }` is a mod's tutorial as JSON: each lesson has a
`name`, a `goal`, a `concept` and ordered `steps`; each step a `kind` (a
`QuestKind` name or a short form: `obtain`, `craft`, `visit`, `advancement`,
`use`, `kill`, `read`, `place`, `build`, `interact`, `checklist`), a `target`,
and optionally `count`, `with`, `title`, `note`, `role` (`core`, `side`,
`reference`), `icon`, `milestone`, `tasks[]` and `pattern { state, neighbours[] }`.
An unknown kind, role or side is a parse error. `toQuests()` turns the steps
into quests, each needing the core step before it (across lessons too), and
`toSections()` gives one section per lesson with the concept as intro and the
goal. `problems()` reports lessons without a name, goal or steps, more than one
milestone in a lesson, repeated steps, and every id `QuestValidator` does not
find in the game (targets, `with` items, pattern blocks, task targets and
icons). The plan holds no ids of its own: they come from whatever produced it.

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
- ranks items (`MilestoneRanker`) by reach: the number of the mod's recipes
  using the item times the share of all its uses that are in this mod. Ingots
  and plates that every mod uses sink; machines (blocks with a block entity)
  and end products built from crafted parts get a bonus. Stonecutter and shape
  variants (stairs, slabs, walls...) and recolouring recipes do not count, and
  colour and wood variants (an oak and a birch cabinet) fold together. An item
  the mod's guide passages name in backticks (`` `create:shaft` ``) scores 2
  more. An item with a score of at least 1 qualifies;
- sizes the chapter by rule, with no fixed cap: every dimension, boss and
  task or goal advancement of the mod, the square root of its number of
  challenge advancements, and `ceil(2.5 * sqrt(q))` of its `q` qualifying
  items (9 give 8, 100 give 25, 400 give 50), with at most `2 + n / 15` of the
  `n` picked items sharing a first or last word. A chapter with fewer than 8
  quests is topped up with lower-scored items. An item an advancement already
  shows is left out. The station of a picked item (below) is added when no
  picked quest provides it;
- finds each recipe type's station (`Stations`): the block that runs it, from
  `resources/quest/stations.txt` (vanilla furnaces, Create, Farmer's Delight,
  Botania, Tinkers' Construct), else an item of the type's mod whose id
  contains the type's stem (milling finds the millstone), machines first;
- links prerequisites: every quest provides an item (an item quest its
  target; an advancement the item it shows, when that is the mod's own and not
  used by every mod). Quest B needs the providers of the items in its
  `RecipeChain` (for an advancement other than the root, the chain of the item
  it shows, never one of its own descendants), the providers of the stations
  it needs (`chainStations`: the item's own, unless it can also be crafted by
  hand, and those of the mod's own parts it cannot do without that only a
  machine makes, followed through its main recipe: a copper valve handle needs
  a copper sheet, so the mechanical press), for an advancement the quest that
  provides the item it shows, and, for an advancement, its nearest picked
  ancestor. `PrerequisiteGraph` breaks cycles and removes links implied by
  others (transitive reduction);
- splits chapters of more than 20 quests into sections (`Sections`):
  advancements by branch of the mod's advancement tree (a branch of more than
  20 splits again one level deeper), dimensions and bosses into
  "Exploration"; an item joins the section of its first prerequisite (its
  station, else a part), so a machine's page also holds what it makes, and an
  item with no prerequisite groups by the recipe type that makes it
  ("Crafting", "Gathering" when nothing makes it). Groups of fewer than 3 go to
  "More" ("Getting started" when it holds the root and comes first). Sections
  are ordered after the sections they need, a prerequisite still in a later
  section moves into the earliest section that needs it, and sections above
  20 are cut in depth order, so no quest needs one of a later section;
- builds a mod with a progression tutorial (`Tutorial`, below) from it
  instead: its steps are the item quests, with the mod's dimensions, bosses
  and advancements as above and any missing station. A step's note opens its
  quest (or the advancement that shows its item). An advancement that is a
  step does not follow the advancement tree, since a mod's tree is often one
  display chain; within a stage, a step that needs nothing of its own stage
  follows the step before it. Each stage is a section with its prose as intro;
  other quests join the stage of their latest prerequisite, and the stages
  keep their order wherever their prerequisites allow
  (`Sections.stages`, `flowForward` keeping order);
- writes the tutorial text (`TutorialText`): the advancement's own text, a
  `How:` line (the station and ingredients by name), a `Guide:` line and a
  `Next:` line (the quests that need this one, or what the item makes, dyed
  copies left out). The guide line comes from `GuideHowTo`: the best guide
  passages of the mod are searched by the quest's title and id (for an
  advancement also the item it shows and the mod's items its text names), and
  the passage that names the subject best (in its heading, then at the start
  of a sentence, then anywhere) gives up to two sentences. Its guide and
  source page join the quest's sources. Each section gets an `intro` from the
  guide passage that best matches its name and quests (each passage used
  once), and the chapter summary starts with the guide's overview;
- links quests of different mods (`CrossLinks`, below);
- places chapters on the map (`MapLayout`): a mod sits right of the mods it
  builds on; a chapter with a saved position keeps it.

### Links between mods' quests

`CrossLinks` links quest B to quest A of another mod when B's recipe chain asks
for A's item by name: as a direct ingredient, or through a tag of at most 2
members (any log satisfies `#minecraft:logs`, so wide tags never link).
Links are soft: they show which quests of other mods help first and never lock
a quest. To keep the graph readable:

- items that more than 2% of all recipes take (and at least 20) never link;
- a candidate whose item is in another candidate's chain is dropped, keeping
  the nearest part;
- a link already reached through one of B's prerequisites, or through a link
  of one of them, is dropped;
- at most 2 links into a quest, 3 from one chapter to another, and a fifth of a
  chapter's quests (at least 3) leaving a chapter. Quests are visited
  shallowest first, so the foundational links win the caps.

Each pair of chapters joined by links gets a `REQUIRES` edge on the pack map,
weighted by the link count and naming the items (a declared dependency keeps
`ADDON_OF` and takes the concrete reason). Links are recomputed on every
build and update; recipe chains are cached per build.

### Step B: LLM pass

`ChapterWriter` rewrites a chapter one section per model call. Each call gets
the section's skeleton quests in recipe order (each with its skeleton text, the
quests it unlocks and the station that makes its item), up to 10 other
candidates of the mod, and two kinds of retrieved knowledge:

- up to four mod guide passages (BM25 over the notes written from each mod's
  wiki, CurseForge page and mcmod.cn, that mod only), searched by the chapter,
  section and quest titles, each with its source page;
- `ModKnowledgeBase` documents for every quest target: what the game's
  registries and recipes say about it (how it is made, what uses it, which tool
  mines it), so mods without a guide still get grounded text.

The model may reorder the quests, drop weak ones (keeping at least 60%) and add
up to 3, and writes titles and 3 to 5 line descriptions as JSON: why the player
wants the quest and what it unlocks, how to get it, and a tip from the guide.
`QuestValidator` checks every target, icon and prerequisite against the
registries and the world's dimensions and advancements. Unknown ids are
dropped and listed back for up to two correction rounds; a section that still
fails keeps its skeleton quests. Prerequisites are resolved across the whole
chapter and reduced again, and the sections are put back in prerequisite order
(`Sections.flowForward`). `QuestWriter` runs this on a background thread for
every chapter still marked `skeleton` whose mod has no tutorial (a tutorial
chapter keeps its quests and the tutorial's words), one mod at a time, saving after each,
so a large pack is written across sessions while the player plays. The
knowledge-base facts are read on the main thread before the worker starts.

### Triggers

`QuestClient` waits for the first recipe sync after login, then loads the
graph saved for the current fingerprint. Without one it updates the most
recent graph (`QuestUpdater`: only added, removed or updated mods' chapters
and the edges touching them), or builds the whole graph when none exists. The
pack is read on the main thread; building and saving run on a worker thread
behind a progress toast.

## Retrieval for `/aitutor`

`TutorEngine` sends three mod guide passages and three `ModKnowledgeBase`
documents that match the question as evidence, and gives the model two search
tools: `search_mod_guides` and `search_game_knowledge`. The knowledge base is
built from the client level on first use and dropped when the server sends new
recipes.

## Progress

`ProgressTracker` checks once a second: inventory counts (`OBTAIN_ITEM`),
`AdvancementCollector` (`ADVANCEMENT`), the current dimension and dimension
changes (`VISIT_DIMENSION`), and crafted items, used blocks and killed
creatures from `ActivityRecorder` and the client crafting event
(`CRAFT_ITEM`, `USE_BLOCK`, `KILL_ENTITY`). `ActivityRecorder` also records
placed blocks with their position (`PLACE_BLOCK`), the item held when a block
is right-clicked (`INTERACT`), and a container screen that opens within 2
seconds of a right-click as that block's screen. Placement, use and kill
events are taken from the integrated server, so they count in single player.
For each block placed since the last check, the tracker looks for every
unfinished `BUILD` pattern with its centre at that block or next to it
(`BuildPattern.matches`). Finished checklist tasks are saved as they happen
(`ProgressEvaluator.newTasks`). `ProgressEvaluator` decides what completed; a
quest is available once its core prerequisites in its own chapter are done.
Links to other mods' quests never lock a quest.

## Quest screen

`QuestScreen` shows one section of a chapter at a time (`<` and `>` page
through them), laid out in columns by prerequisite depth. Quests the section
needs from other sections, and linked quests of other mods (blue), are drawn
as faded nodes in a column to the left; clicking one opens its chapter and
section. With no quest selected, the detail panel shows the section's name and
intro and the chapter summary. For a quest it shows the description (How,
Guide and Next lines in their own colours), the recipe, the prerequisites, the
quests of the chapter it unlocks, the recommended quests of other mods and the
quests of other mods that use this one. The mouse wheel over the panel scrolls
it; its buttons stay at the bottom.

## Mod guides

Guides are markdown notes in `mc-mod/src/main/resources/mod_guides/<modid>/`,
bundled in the jar, plus `config/mctutor/mod_guides/<modid>/` for the user's
own (a file there replaces a bundled file of the same name). A folder is
loaded only if it has a `sources.md`. Each file may start with front matter
(`title`, `sources`, `aliases`); the body is cut into passages at `## `
headings and at paragraph breaks past 900 characters. The BM25 tokenizer
splits Han text into bigrams, so Chinese questions match.

A folder's `tutorial.md` (`Tutorial`) is also kept whole: each `## ` heading is
a stage, the prose under it the stage's intro, and each line
``- `modid:item`: note`` a step, in the order a player makes them. A user's
`tutorial.md` replaces the bundled one. Create and Farmer's Delight have one;
the `tutorialStepsAreRegisteredItems` GameTest checks every step id.

`mod_guides/skipped.txt` lists loaded mods left without a guide (libraries).
The `everyLoadedModHasAGuideOrIsSkipped` GameTest fails for any other loaded
mod without a guide.
