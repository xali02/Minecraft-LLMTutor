# Architecture

Everything runs inside the Forge mod in `mc-mod/`. The companion is
server-authoritative. The client adds the settings screen, key bindings,
skin rendering and voice capture.

## Per-tick loop

`CompanionEntity` ticks its `AgentBrain` on the server:

```
WorldObserver.tick → ThreatMonitor.tick → TaskManager.tick → SkillRunner.tick
```

- **Skills** are small state machines that verify their own results: mining
  counts the drops that actually arrive, building inspects every block.
  Each skill has a timeout and returns a `FailureReason`.
- **Tasks** are ordered steps with a priority. A higher-priority task (combat)
  suspends the current one, which resumes afterwards. A failed step can ask a
  `ReplanHandler` for new steps.
- **The LLM** is called only when a task starts or a step fails, never per
  tick. Its plan is JSON checked by `PlanValidator` against the skill catalog
  and the registries, with up to two correction rounds. The HTTP call runs off
  the server thread, and the result is applied back on it.

## Packages (`mc-mod/src/main/java/com/mctutor/`)

| Package | Responsibility |
|---|---|
| `agent` | `AgentRegistry` (entity type), `AgentBrain`, `AgentContext` |
| `agent/entity` | `CompanionEntity` (backpack, owner, synced skin, NBT), `CompanionAppearance` (validated rename and skin) |
| `agent/observe` | `WorldObserver` (cached entity and block scans), `TerrainRisk` (lava, fire, drops) |
| `agent/skill` | Skill contract and runner; `movement`, `block`, `inventory` and `explore` skills |
| `agent/task` | `AgentTask` state machine, `TaskManager` (preemption, queue, async plans) |
| `agent/llm` | `SkillCatalog`, `PlanValidator`, `PlannerPrompt`, `PlannerKnowledge`, `LlmPlanner` |
| `agent/combat` | `CombatProfiles`, the pure `CombatEvaluator`, `CombatSkill`, `ThreatMonitor` |
| `agent/crafting` | `CraftingPlanner` (recipe chains from the live recipe list), `CraftItemSkill` |
| `agent/building` | `Blueprint`, `BuildSkill`, `StructureInspector`, `SiteFinder`, `PrepareMaterialsSkill` |
| `agent/adapter` | `ModAdapter` (JSON), `AdapterRegistry`, `ModCapabilities` (auto profile), `MachineAccess`, `SmeltSkill` |
| `agent/knowledge` | `Bm25Index` and `ModKnowledgeBase` (one document per item, block, creature, machine, note, mod) |
| `agent/memory` | `CompanionMemory`, `FactExtractor`, `MemoryStore`, `ChatProtocol`, `ChatService`, `ChatEvents` |
| `agent/command` | The `/companion` command tree |
| `agent/gametest` | In-world GameTests |
| `client/engine` | DeepSeek client, `EngineConfig`, and the tutor's tool loop |
| `client/screen`, `client/settings` | `CompanionSettingsScreen`, `ClientSettings` |
| `client/voice` | `VoiceInput` (push-to-talk), `WavEncoder`, `TranscriptionClient` |
| `client/render` | `CompanionRenderer` (wide or slim model), `SkinResolver` |
| `client/context`, `client/knowledge`, `client/http`, `client/command` | The `/aitutor` tutor: context collection, knowledge export, engine facade, client commands |

## Planner prompt contents

For each goal, `PlannerKnowledge` supplies:
- harvest and recipe facts for the item and block ids named in the goal;
- the top BM25 matches from `ModKnowledgeBase`, which covers modded content
  with or without an adapter;
- the places the companion remembers.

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
