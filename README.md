# MCTutor

MCTutor is a Forge 1.20.1 mod that turns a modpack into an in-game quest
tutorial. When you join a world it builds a quest graph for the installed
mods and shows it in a quest book:

- **Pack map**: one node per content mod, with links between mods (one mod's
  recipes use another's items, a declared dependency, or shared material tags).
- **Mod chapter**: the mod's milestones (key machines, core items,
  dimensions, bosses, advancements), laid out by what each needs first: the
  parts in its recipe, the machine that makes it or one of its parts (an iron
  sheet, and a copper valve handle made from a copper sheet, come after the
  mechanical press) and the advancement before it. A mod whose guide folder
  has a progression tutorial (Create and Farmer's Delight) takes its item
  quests, its sections and their order from that tutorial: each stage is a
  section and each step a quest opening with the tutorial's note. Other mods
  pick items by how their recipes use them, with a bonus for items the mod
  guide names. The number of quests grows with the mod's content (no fixed
  limit); a chapter of more than 20 quests is split into sections, and a
  section never needs a quest of a later one. Each section opens with an intro
  from the mod guide.
- **Links between mods**: a quest that uses another mod's milestone item shows
  that quest as recommended first. These links never lock a quest, and they are
  capped so the graph stays readable.
- **Quest detail**: a tutorial description (**How:** the machine and
  ingredients, **Guide:** a passage from the mod guide, **Next:** what the
  quest unlocks or what the item makes), recipe, prerequisites, the quests it
  unlocks, recommended quests of other mods, sources, a
  **Show in JEI** button when JEI is installed, and **Ask tutor**, which opens
  chat with an `/aitutor` question about the quest.

Progress is checked automatically from your inventory, advancements, the
dimensions you enter, and the items you craft, blocks you use or place, items
you use on blocks, block screens you open, small builds you finish and
creatures you kill. A checklist quest is done when all its tasks are. Only a
core quest locks the quests after it; side quests and reference pages can be
skipped. A finished quest shows a toast and unlocks the quests after it.

The quest model also has a typed tutorial format (`TutorialPlan`): lessons
with a goal, a concept and typed steps, checked against the game's ids and
turned into a chapter's quests and sections. See
[ARCHITECTURE.md](ARCHITECTURE.md).

`/aitutor <question>` answers questions in chat through an in-process DeepSeek
client that can look up recipes, uses and mod guides for the installed pack.

## Setup

You need **JDK 17** (Eclipse Temurin). The Forge MDK (1.20.1, Forge 47.4.10)
is in `mc-mod/`.

```powershell
cd mc-mod
.\gradlew.bat runClient
```

The quest graph is built offline from the recipes, registries and
advancements. With a DeepSeek API key, a second pass also writes each
chapter's quest titles and descriptions, one section at a time, from the mod
guides and the game's own registry and recipe facts. Put the key in
`config/mctutor.properties` of the game folder (`run/` in the dev runtime) as
`deepseek.api_key=<key>`; `/aitutor` needs it too.

## Using it

Open the quest book with **K** or the **Q** button above the inventory. Drag to
pan, scroll to zoom, click a mod to open its chapter and a quest for its
details; scroll the detail panel with the mouse wheel. In a long chapter, `<`
and `>` page through its sections. Faded
nodes on the left are quests the section needs from another section or, in
blue, from another mod; click one to jump there. **Backspace** returns to the
pack map. The search box and the
**Available now** filter dim everything else.

| Node colour | Meaning |
|---|---|
| Green | Done (a mod node: every quest done) |
| Yellow | Available: every prerequisite done |
| Grey | Locked |

The ring around a mod node shows the share of its quests done.

| Command | What it does |
|---|---|
| `/aitutor quests rebuild` | Rebuild the whole quest graph |
| `/aitutor quests rebuild <modid>` | Rebuild one mod's chapter |
| `/aitutor <question>` | Ask the tutor |
| `/mctutor export`, `/mctutor query <id>` | Export the modpack knowledge pack; show recipes and tags for an item or tag |
| `/mctutordebug` | Print the collected context JSON and prompt |

## Files

| Path | Content |
|---|---|
| `config/mctutor/quests/<fingerprint>.json` | The quest graph for one mod set |
| `config/mctutor/progress/<world>/<player>.json` | Completed quests and checklist tasks for one world and player |

A graph is saved per mod set (the `ModpackFingerprint` of mod ids and
versions). When the mod list changes, the most recent graph is updated: only
the chapters of added, removed or updated mods are rebuilt, and the other
chapters keep their text and map position. Progress is stored by quest id,
apart from the graph, so a rebuilt graph keeps every completed quest whose id
still exists.

## Mod guides

Notes on how mods work, written from each mod's wiki, CurseForge page and
mcmod.cn, are in `mc-mod/src/main/resources/mod_guides/<modid>/` (one folder
per mod, with a `sources.md` of the pages used). `skipped.txt` lists the
libraries left without one; they get no chapter. Guide passages give each
quest a how-to line offline, go into the chapter-writing pass and into
`/aitutor`, which can also search the guides itself. A second knowledge base,
built from the game's registries and recipes, covers every installed mod,
including those without a guide; it feeds the chapter-writing pass and
`/aitutor` (`search_game_knowledge`). Your own notes go in `config/mctutor/mod_guides/<modid>/` (also with a
`sources.md`).

A guide folder may hold a `tutorial.md`: the mod's progression as `## `
stages, each with a short intro and step lines
``- `modid:item`: why and how``, in the order a player makes them. It is
indexed like the other notes and decides the mod's quests (see Mod chapter);
one in your config folder replaces the bundled one. Chapters built from a
tutorial are not rewritten by the chapter-writing pass.

To test with release mods in the dev runtime, put the jars in
`mc-mod/dev-mods/` (see `mc-mod/dev-mods/README.md`).

See [ARCHITECTURE.md](ARCHITECTURE.md) for the module layout.

## Tests

```powershell
cd mc-mod
.\gradlew.bat build              # JUnit tests
.\gradlew.bat runGameTestServer  # 9 in-world GameTests
```

The quest GameTests build the graph from the mods loaded in the test server,
check that every content mod has a chapter, every quest id and link end
resolves, the link caps and section size hold, that a changed mod set
rebuilds only the changed chapter, and that chapters are connected: no quest
needs one of a later section, and in Create and Farmer's Delight almost every
quest has a prerequisite or a follower, sections are at least 3 columns deep,
an item comes after the machines that make it or its parts, every quest with a
follower names it in its Next line, and at least half carry a guide passage.
They also check that every tutorial step names a registered item and that
every Create item quest is a step of its tutorial.
