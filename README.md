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
to speak (voice input is set up on the settings Voice page).

| Command | What it does |
|---|---|
| `summon`, `dismiss` | Spawn your companion (or teleport it to you); remove it |
| `follow`, `come`, `stop`, `goto <pos>` | Movement |
| `status`, `pause`, `resume`, `cancel` | Task control |
| `mine <block> <count>` | Find, mine and collect blocks; explores if none are nearby |
| `craft <item> <count>` | Craft with sub-recipes; places a crafting table if needed |
| `smelt <item> <count> [kind]` | Use a furnace-type machine nearby, or place one |
| `build house [w d h]`, `repair` | Gather materials, pick a site, build, verify; repair the last build |
| `inventory`, `inspect <pos>`, `equip`, `drop`, `deposit`, `withdraw` | Inventory and chests |
| `do <instruction>` | Plan and run a goal with the LLM |
| `say <text>` | Chat; the reply can start a task |
| `memory [forget <key>]`, `remember <fact>`, `sethome` | View or edit what it remembers |
| `rename <name>`, `skin <skin> [slim]` | Appearance (the settings screen uses these) |
| `adapters [reload\|<mod>]`, `knowledge <query>` | Mod support levels; search the knowledge index |

All commands start with `/companion`. Skins are the nine default skins, or
`file:<name>` for `config/mctutor/skins/<name>.png`, or `player:<Name>`.

Voice input records the microphone and sends it to an OpenAI-compatible
`/audio/transcriptions` endpoint (hosted Whisper or a local whisper.cpp
server). The transcript is sent as `/companion say` or `/companion do`.

## Memory

Each companion's memory is a JSON file in the world save:
`<world>/mctutor/companions/<uuid>.json`. It keeps:
- short facts about you (name, likes, instructions), extracted from your
  messages and from the model's reply;
- a rolling summary of older conversation, plus the last few lines;
- named places (home, buildings);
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
- To test with release mods in the dev runtime, put the jars in
  `mc-mod/dev-mods/` (see `mc-mod/dev-mods/README.md`).

See [ARCHITECTURE.md](ARCHITECTURE.md) for the module layout.

## Tests

```powershell
cd mc-mod
.\gradlew.bat build              # JUnit tests
.\gradlew.bat runGameTestServer  # 30 in-world GameTests (33 with Farmer's Delight in dev-mods/)
```

The two live LLM tests run only when the `MCTUTOR_LIVE_API_KEY` environment
variable is set.
