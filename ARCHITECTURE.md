# Architecture

Everything runs inside the Forge mod in `mc-mod/`, on the client. The quest
graph is built from what the client can see; in single player the full
advancement tree is read from the integrated server.

## Packages (`mc-mod/src/main/java/com/mctutor/`)

| Package | Responsibility |
|---|---|
| `quest` | The quest graph and its generation, with no client classes (GameTests use it on the server) |
| `client/quest` | `QuestClient` (join trigger, background builds, progress), `ProgressTracker`, `QuestFeedback` (toasts, sounds and lesson summaries for completed quests), `QuestSounds`, `QuestWriter` (LLM pass), `QuestToast`, `JeiBridge` |
| `client/screen` | The quest book: `QuestScreen` (frame, chapter list, chapter and lesson pages), `QuestCard`, `PackMapView`, `QuestHud` (pinned objective), `BookMemory` (last position per world) |
| `client/book` | Quest book logic with no rendering: `BookIndex`, `LessonPath`, `NodeShape`, `ContinueRule`, `BookState` and `BookStore`, `TextWrap`, `QuestText`; motion and input: `Motion`, `Anim`, `Glow`, `Inertia`, `Scroll`, `HoverSound`, `Clicks`, `KeyNav`; `Unlocks`, `LessonDone` |
| `client` | `ClientKeys`: the K key binding, the objective key and the inventory button; `ClientSettings`: `config/mctutor-client.toml` |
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
read and write the JSON files. The chapter id `mctutor_main_path`
(`Chapter.MAIN_PATH_ID`) is reserved for the main path chapter, which the
quest book lists in its own group.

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

`QuestScreen` draws a book. The left page lists the chapters in the groups of
`BookIndex.groups`: "Main path" with the `Chapter.MAIN_PATH_ID` chapter when
the graph has it, then "Mods" by title. The right page is one of three pages:

- **Chapter**: icon, title, progress and summary, then the lessons
  (`Chapter.views()`: the sections, or one lesson of every quest in a chapter
  without sections), each with its milestone's icon, its goal (else its intro,
  else its quest count) and a progress bar.
- **Lesson**: the lesson's quests as a path (`LessonPath`) beside a card. One
  quest per row, each below the lesson quests it needs, keeping the lesson's
  order and following a chain where the prerequisites form one; the rows swing
  in a zig-zag of three steps. A prerequisite in the row above is a short
  line; one further up runs down a gutter lane left of the path (a lane is
  shared by lines whose rows do not overlap or that leave the same quest; at
  most 4 lanes). Lines are drawn before nodes and titles, and titles sit right
  of the nodes, so no line crosses text. Prerequisites outside the lesson and
  the `QuestGraph.questLinks` into a quest are badges under its title (up to
  3, then "+n"); a badge opens its quest's lesson. `NodeShape` picks the
  outline: a square for `OBTAIN_ITEM` and `CRAFT_ITEM`, a hexagon for
  `KILL_ENTITY`, a star for the lesson's milestone (its last core quest on the
  path) and a circle for any other quest; the frame colour is the status.
  Titles wrap to two lines (`TextWrap`).
- **Pack map** (`PackMapView`): one node per chapter at its map position with
  the mod edges; drag to pan, scroll to zoom, double-click to centre.

`QuestCard` draws the selected quest: status and role, what to do in the
game's names, the lesson goal, the description as paragraphs (`QuestText`:
How, Guide and Next lines with their labels), the checklist (a `READ` task is
ticked off by a click), the recipe, and the quests it needs and unlocks and
those of other mods linked to it, each opening its quest. Its buttons (Ask
tutor, Show in JEI, Mark done) stay at the bottom. With no quest selected, it
shows the lesson's goal, concept (intro) and milestone. The mouse wheel
scrolls the chapter list, the chapter page, the path and the card (see below).

`ContinueRule` picks where Continue goes: the first available core quest of
the open chapter, lesson by lesson in path order, else of the other chapters
in sidebar order; else the first available side or reference quest the same
way. `BookMemory` keeps a `BookState` (page, chapter, lesson name and index,
quest, pin, seen quests) per world in `config/mctutor/book/<world>.json`, written when the
book closes. On reopening, `BookState.resolve` follows the selected quest to
its current lesson, else finds the lesson by name, else by index; with
nothing saved the book opens at the Continue target. `QuestHud` is a HUD
overlay that shows the Continue target in the top left corner while the pin is
on (not with F1 or F3); the book's Pin button and the `TOGGLE_OBJECTIVE` key
(not bound by default) switch it.

### Motion, sounds and keys

All timing is in pure classes of `client/book`, read against `Util.getMillis()`
each frame. `Motion` has the easing curves (`outCubic`, `inOutCubic`,
`outBack`), `approach` (exponential smoothing by half-life, the same for any
frame rate) and `pulse` (a cosine wave); `Anim` is a one-shot progress from a
start time. Each scrolled panel is a `Scroll`: a wheel notch pushes an
`Inertia` (speed halving every 70 ms, integrated exactly, stopping below
0.005 px/ms) that coasts 28 pixels in total; `glideTo` eases to a target in
260 ms (centring a quest, keeping the arrow-key selection in view); either
end stops the coast. `PackMapView` keeps a shown pan and zoom that approach
their targets (half-life 45 ms); the wheel zooms the target around the
cursor, a drag moves the pan directly, and a release within 60 ms of the last
drag movement flings an `Inertia` per axis (half-life 120 ms).

`Glow.toward` eases each node's hover level (half-life 40 ms); path nodes,
lesson rows and map nodes scale up to 15 % (12 % for lesson rows) around
their centre with it. The selected quest has a halo that pulses every
1.4 s. When the selected quest changes, the card is drawn 28 pixels to the
right and slides into place in 220 ms (its click regions move with it). Rows,
nodes, lines and map links outside their panel are skipped (`Clicks.visible`),
which also skips their badge lookups.

`Unlocks` finds quests unlocked since the book was last open:
`BookState.seen` (saved as `seen` in the book file) holds the quests the book
counted as available. On opening, every available quest not in it is new
(none when `seen` is missing, the first opening in a world). A new quest's
node flashes once (`Glow.once`: a ring that spreads and fades over 1.4 s) the
first time it is drawn, and until then a pulsing dot marks its chapter in the
sidebar and its lesson row. On closing, the seen list becomes everything
available now plus what was seen before, minus new quests never drawn, so
they flash at the next opening.

`ProgressTracker` and the Mark done button pass newly completed quests to
`QuestFeedback`: a `QuestToast` per quest with its icon and the titles of the
quests it unlocked (`ProgressEvaluator.unlockedBy`; a 44 pixel toast with a
third line), and for each lesson whose quests are now all done
(`LessonDone.finishedBy`) a lesson toast and an entry in a queue (at most 4,
cleared on logout). The open book takes the oldest entry and shows the
summary panel over the dimmed book with its widgets hidden: the milestone
icon, lesson, chapter and quest count, up to 4 quests it unlocked in other
lessons, and Next lesson (Continue after a chapter's last lesson) and Close.
It grows in over 300 ms with `outBack`; its buttons take clicks once it is
fully open.

`QuestSounds` plays vanilla events through the sound manager as interface
sounds: `BOOK_PAGE_TURN` (pitch 1.0, volume 1.0) when the book opens and when
a chapter, lesson, the pack map, Continue's target in another lesson, or the
previous page opens; `UI_BUTTON_CLICK` (1.0, 0.25) when a quest is chosen, a
checklist line is ticked or a panel button is pressed; `UI_BUTTON_CLICK`
(pitch 1.8, volume 0.08) on hover; `NOTE_BLOCK_CHIME` (pitch 1.4, volume 0.7)
when quests complete; `UI_TOAST_CHALLENGE_COMPLETE` (1.0, 0.8) instead when
that also finishes a lesson. One completion sound plays per batch of quests.
The hover sound uses `HoverSound`: click regions carry a key (`c:`, `l:`,
`q:`, `b:`, `m:` and the panel's rows and buttons); the sound plays when the
key under the mouse changes to a new node, never again while it stays, and at
most every 80 ms (a node reached sooner sounds when the gap ends, if the mouse
is still on it). `ClientSettings` registers `bookSounds` in
`config/mctutor-client.toml` (Forge client config); the sidebar's Sounds
button sets and saves it, and every `QuestSounds` call checks it.

Keys (not while typing in the search box): `KeyNav.pathOrder` lists a lesson's
quests by path row; Up and Left select the one before, Down and Right the one
after (`KeyNav.step`: stops at the ends; with nothing selected, Down picks the
first and Up the last). On a chapter page the arrows move a pulsing outline
over the lesson rows and Enter opens it. Tab and Shift+Tab cycle the lessons
(`KeyNav.cycle`), or open the outlined, first or last lesson from a chapter
page. Backspace goes back a page. `Clicks` detects a double-click (300 ms,
4 pixels): on the path it centres the quest under the mouse or the selected
one, on the pack map it centres the point clicked. On the summary panel Enter
and Space take its main button, Esc and Backspace close it.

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
