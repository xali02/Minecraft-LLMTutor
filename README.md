# MCTutor

MCTutor is a Forge 1.20.1 mod with two parts:

- **AI tutor**: `/aitutor <question>` collects your game context (inventory,
  biome, dimension, position, installed mods, recent activity) and answers
  in chat through an in-process DeepSeek client.
- **AI companion**: a server-side NPC that follows you, mines, explores,
  fights, crafts, smelts and builds. It plans multi-step goals with the LLM,
  remembers what you tell it, and works with content from other mods.

## Setup

You need **JDK 17** (Eclipse Temurin). The Forge MDK (1.20.1, Forge 47.4.10)
is in `mc-mod/`.

```powershell
cd mc-mod
.\gradlew.bat runClient
```

Open settings with **K** or `/mctutor config` and enter your API key on the
LLM page. It is saved to `config/mctutor.properties` (`deepseek.api_key`).
The other pages set the companion's name and skin and the voice options.

## Using the companion

Summon it with `/companion summon`. Then talk to it in chat by name
(`Alex, bring me 10 oak logs`), use `/companion say <text>`, or hold **V**
to speak (see [Voice](#voice)).

| Command | What it does |
|---|---|
| `summon`, `dismiss` | Spawn your companion (or teleport it to you); remove it |
| `follow`, `come`, `stop`, `goto <pos>` | Movement; these replace the current task |
| `status`, `pause`, `resume`, `cancel` | Task control; `status` lists queued tasks, `cancel` skips to the next |
| `mine <block> <count>` | Find, mine and collect blocks; explores if none are nearby |
| `craft <item> <count>` | Craft with sub-recipes; places a crafting table if needed |
| `smelt <item> <count> [kind]` | Use a furnace-type machine nearby, or place one |
| `build house [w d h]`, `repair` | Gather materials, pick a site, build, verify; repair the last build |
| `inventory`, `inspect <pos>`, `equip`, `drop`, `deposit`, `withdraw` | Inventory and chests |
| `do <instruction>`, `do now <instruction>` | Plan and run a goal with the LLM; `now` drops the current task |
| `say <text>` | Chat; the reply can start one or more tasks |
| `zone [list]`, `zone protect\|free <radius> [name]`, `zone remove <name>`, `zone mode strict\|auto\|free` | Where it may break and place blocks on its own |
| `stance [passive\|defensive\|aggressive]` | How readily it fights (default `defensive`) |
| `memory [forget <key>]`, `remember <fact>`, `sethome` | View or edit what it remembers |
| `rename <name>`, `skin <skin> [slim]` | Appearance (the settings screen uses these) |
| `adapters [reload\|<mod>]`, `knowledge <query>` | Mod support levels; search the knowledge index |
| `guides [missing\|search <query>\|reload]` | Mods with guides; loaded mods without one; search the guides; reload them |

All commands start with `/companion`. Skins are the nine default skins, or
`file:<name>` for `config/mctutor/skins/<name>.png`, or `player:<Name>`.

A new request waits in a queue behind the current task (a chat message can
hold several requests, done in order). Following is replaced instead.

Besides the commands, the planner can use these skills for a goal:
follow, return to you, walk to a position, gather blocks, explore for a
block, dig down, make room, collect items, equip, drop, craft, smelt, fight,
deposit into a chest, withdraw from a chest, give items to you, use (right-click)
a block, place a block, harvest and replant crops, eat, and wait.

The companion right-clicks blocks as a player (a Forge fake player holding its
item), so levers, composters and modded machines react as they do for you. It
follows you through portals and other teleports to another dimension when it
is following you or idle within 32 blocks; `/companion summon` brings it from
another dimension.

### Getting there

The companion opens wooden doors and fence gates on its way and closes them
behind it. When walking cannot reach a target (a wall, a ledge two or more
blocks high, a gap), it plans a detour that may break blocks in the way,
bridge, build a step, pillar up with dirt or cobblestone from its backpack,
or dig down. It never breaks blocks with a block entity, blocks next to lava,
blocks under sand or gravel, or adapter-protected blocks. Zones decide where
else it may change the world:

| Zone mode | Breaking and placing on its own |
|---|---|
| `auto` (default) | Allowed in the wild; not near remembered places (24 blocks around home, 12 around others) or within 2 blocks of player-made blocks (planks, glass, doors, beds, containers...) |
| `strict` | Only inside `free` zones |
| `free` | Anywhere outside `protected` zones |

`protected` zones also stop it from mining requested blocks there. In `auto`
and `strict` mode it does not mine requested blocks near remembered places.

### Several steps for one request

When a step fails for a missing tool, material, fuel or furnace, the
companion inserts the steps that get it and then retries: no pickaxe for
stone means craft one, no planks means gather logs, no iron ingots means
smelt raw iron, which means mining iron ore. Each need is tried at most
twice, and at most 12 such steps are added to one task.

### Fighting

| Stance | Fights |
|---|---|
| `passive` | Nothing; backs away from attackers and fights only when cornered |
| `defensive` (default) | Enemies that attack it within 6 blocks (shooters within their range), that attack you, or that come within 2.5 blocks |
| `aggressive` | Every hostile creature within 12 blocks |

Outside `aggressive`, it stops chasing an enemy that leads it more than 12
blocks from where the fight began, and leaves it alone for 30 seconds unless
it attacks again. Between fights it eats food from its backpack when below
70% health.

### Voice

Hold **V** to speak. By default speech is transcribed on your computer by
[whisper.cpp](https://github.com/ggml-org/whisper.cpp), with no API key. Install
the program and a model (about 140 MB) into the dev runtime's config folder:

```powershell
.\scripts\setup-whisper.ps1
```

Use `-Model small` for better accuracy or `-ConfigDir <path>` for another
game folder. On the Voice settings page, Speech-to-text can be switched to
`API`, which sends the recording to an OpenAI-compatible
`/audio/transcriptions` endpoint. The transcript is sent as `/companion say`
or `/companion do`.

## Memory

Each companion's memory is a JSON file in the world save:
`<world>/mctutor/companions/<uuid>.json`. It keeps:
- short facts about you (name, likes, instructions), extracted from your
  messages and from the model's reply;
- a rolling summary of older conversation, plus the last few lines;
- named places (home, buildings);
- zones, the zone mode and the combat stance;
- recent task outcomes.

Only this compact block goes into each chat prompt.

## Other mods

- Mods without an adapter are profiled from the registries: tools, weapons,
  food, ores, hostile mobs, and recipe types. A knowledge index (BM25) over
  every item, block, creature, recipe and adapter note supplies the planner
  with relevant facts for each goal.
- Adapters (JSON) add combat profiles, protected blocks, machines and notes.
  They are read from `data/<ns>/mctutor_adapters/*.json` in any mod or
  datapack, and from `config/mctutor/adapters/*.json`.
- Mod guides: notes on how mods work, written from each mod's wiki, CurseForge
  page and mcmod.cn, in `mc-mod/src/main/resources/mod_guides/<modid>/`
  (one folder per mod, with a `sources.md` of the pages used). Guides exist for
  Create, Farmer's Delight, Tinkers' Construct, Botania, Waystones,
  Sophisticated Backpacks, JEI, Jade, AppleSkin, Patchouli and Curios.
  `skipped.txt` lists the libraries left without one. Passages for installed
  mods that match your question go into the companion's chat and planner
  prompts and into `/aitutor`, which can also search the guides itself. Your
  own notes go in `config/mctutor/mod_guides/<modid>/` (also with a
  `sources.md`); `/companion guides reload` reads them again.
- To test with release mods in the dev runtime, put the jars in
  `mc-mod/dev-mods/` (see `mc-mod/dev-mods/README.md`). The game runs with a
  3 GB heap.

See [ARCHITECTURE.md](ARCHITECTURE.md) for the module layout.

## Tests

```powershell
cd mc-mod
.\gradlew.bat build              # JUnit tests
.\gradlew.bat runGameTestServer  # 50 in-world GameTests (55 with Farmer's Delight in dev-mods/)
```

The two live LLM tests run only when the `MCTUTOR_LIVE_API_KEY` environment
variable is set.
