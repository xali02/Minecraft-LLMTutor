# Architecture

Everything runs inside the Forge mod in `mc-mod/`. The companion is
server-authoritative. The client adds the settings screen, key bindings,
skin rendering and voice capture.

## Per-tick loop

`CompanionEntity` ticks its `AgentBrain` on the server:

```
WorldObserver.tick → ThreatMonitor.tick → TaskManager.tick → SelfCare.tick → SkillRunner.tick
```

- **Skills** are small state machines that verify their own results: mining
  counts the drops that actually arrive, building inspects every block.
  Each skill has a timeout and returns a `FailureReason`.
- **Tasks** are ordered steps with a priority. A higher-priority task (combat)
  suspends the current one, which resumes afterwards. An equal-priority task
  queues behind it, unless the current task is open-ended (following) or the
  submitter asks to replace it. A step that fails for a missing tool,
  material, fuel or furnace gets prerequisite steps inserted before it
  (`Prerequisites`); otherwise a failed step can ask a `ReplanHandler` for new
  steps.
- **Movement** follows vanilla paths through doors and fence gates
  (`CompanionNavigation`, `DoorHelper`). When no path reaches the target,
  `MoveToSkill` hands over to `RouteSkill`: `RoutePlanner` (pure A*) plans
  walking, stepping up, dropping, bridging, pillaring, tunnelling and digging
  down over a `WorldRouteGrid` that applies break times, hazards and
  `ZoneRules`.
- **The LLM** is called only when a task starts or a step fails, never per
  tick. Its plan is JSON checked by `PlanValidator` against the skill catalog
  and the registries, with up to two correction rounds. The HTTP call runs off
  the server thread, and the result is applied back on it.

## Packages (`mc-mod/src/main/java/com/mctutor/`)

| Package | Responsibility |
|---|---|
| `agent` | `AgentRegistry` (entity type), `AgentBrain`, `AgentContext`, `SelfCare` (eats to heal) |
| `agent/navigation` | `CompanionNavigation` (gate-aware paths), `DoorHelper`, `RoutePlanner`, `WorldRouteGrid`, `RouteSkill` (detours) |
| `agent/zone` | `ZonePolicy` (pure zone and mode rules), `ZoneRules` (applied to the world, player-built detection) |
| `agent/entity` | `CompanionEntity` (backpack, owner, synced skin, NBT), `CompanionAppearance` (validated rename and skin), `CompanionHands` (fake-player right-clicks), `CompanionTravel` (follows the owner across dimensions) |
| `agent/observe` | `WorldObserver` (cached entity and block scans), `TerrainRisk` (lava, fire, drops) |
| `agent/skill` | Skill contract and runner; `movement`, `block`, `inventory` and `explore` skills |
| `agent/task` | `AgentTask` state machine, `TaskManager` (preemption, queue, async plans), `Prerequisites` |
| `agent/llm` | `SkillCatalog`, `PlanValidator`, `PlannerPrompt`, `PlannerKnowledge`, `LlmPlanner` |
| `agent/combat` | `CombatProfiles`, the pure `CombatEvaluator` (with stances), `CombatSkill`, `ThreatMonitor` |
| `agent/crafting` | `CraftingPlanner` (recipe chains from the live recipe list), `CraftItemSkill` |
| `agent/building` | `Blueprint`, `BuildSkill`, `StructureInspector`, `SiteFinder`, `PrepareMaterialsSkill` |
| `agent/adapter` | `ModAdapter` (JSON), `AdapterRegistry`, `ModCapabilities` (auto profile), `MachineAccess`, `SmeltSkill` |
| `agent/knowledge` | `Bm25Index` and `ModKnowledgeBase` (one document per item, block, creature, machine, note, mod) |
| `agent/knowledge/guide` | Mod guides: `GuideParser` (front matter, `##` sections), `GuideLibrary` (folders, BM25 search), `ModGuides` (bundled and config folders, installed-mod filter) |
| `agent/memory` | `CompanionMemory`, `FactExtractor`, `MemoryStore`, `ChatProtocol`, `ChatService`, `ChatEvents` |
| `agent/command` | The `/companion` command tree |
| `agent/gametest` | In-world GameTests |
| `client/engine` | DeepSeek client, `EngineConfig`, and the tutor's tool loop |
| `client/screen`, `client/settings` | `CompanionSettingsScreen`, `ClientSettings` |
| `client/voice` | `VoiceInput` (push-to-talk), `WavEncoder`, `LocalWhisper` (whisper.cpp), `TranscriptionClient` (API) |
| `client/render` | `CompanionRenderer` (wide or slim model), `SkinResolver` |
| `client/context`, `client/knowledge`, `client/http`, `client/command` | The `/aitutor` tutor: context collection, knowledge export, engine facade, client commands |

## Planner prompt contents

For each goal, `PlannerKnowledge` supplies:
- harvest and recipe facts for the item and block ids named in the goal;
- the top BM25 matches from `ModKnowledgeBase`, which covers modded content
  with or without an adapter;
- the two best mod guide passages for the goal;
- the places the companion remembers.

## Mod guides

Guides are markdown notes in `mc-mod/src/main/resources/mod_guides/<modid>/`,
bundled in the jar, plus `config/mctutor/mod_guides/<modid>/` for the user's
own (a file there replaces a bundled file of the same name). A folder is
loaded only if it has a `sources.md` listing the wiki, CurseForge or mcmod.cn
pages the notes were written from. Each file may start with front matter
(`title`, `sources`, `aliases`); the body is cut into passages at `## `
headings and at paragraph breaks past 900 characters. Aliases (display and
Chinese names) are searched but not shown, and the BM25 tokenizer splits Han
text into bigrams, so Chinese questions match.

Only guides of loaded mods are returned. They reach the model in three places:
- `ChatService` adds up to three passages (1.5k characters) to each chat prompt;
- `PlannerKnowledge` adds two to the planner facts;
- `/aitutor` sends three as evidence and offers the `search_mod_guides` tool.

`mod_guides/skipped.txt` lists loaded mods checked and left without a guide
(libraries). Any other loaded mod without a guide is logged when the server
starts and listed by `/companion guides missing`; the
`everyLoadedModHasAGuideOrIsSkipped` GameTest fails until it gets one.

## Player identity

The companion is a `PathfinderMob`, so it keeps mob pathfinding, doors and
detours. Where a mob cannot act like a player, it acts through one:
- `CompanionHands` right-clicks blocks with a Forge `FakePlayer` placed at the
  companion and holding its main-hand item. The held stack is handed back
  afterwards and anything the block gave goes into the backpack.
- `CompanionTravel` moves a companion that is following its owner, or idle
  within 32 blocks, to the owner's new position when the owner changes
  dimension, then resumes following. `/companion summon` also fetches it from
  another dimension.

The observation and inventory come from the `WorldObserver`, the source of
truth for current state.

## Mod support levels

| Level | Meaning |
|---|---|
| `full` / `partial` | An adapter describes the mod |
| `auto` | No adapter. Its content is handled through vanilla interfaces: crafting recipes, harvest tags, attributes, item handlers. Recipe types with no skill or machine adapter are listed by `/companion adapters` as needing an adapter |

## Memory

- `ChatService` makes one model call per message. The prompt carries the
  memory block (about 1.4k characters at most) instead of the full history.
- The reply is JSON: `reply`, optional `goal`, `remember`, `forget`.
- A goal becomes a planned task.
- When more than ten recent lines accumulate, the oldest are folded into the
  summary with a second, short call. If that call fails, a local fallback
  summary is used.
