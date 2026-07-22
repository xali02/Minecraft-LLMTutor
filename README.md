# MCTutor

An in-game AI tutor for Minecraft. A Forge mod collects the player's current
context (inventory, biome, dimension, position, installed mods) alongside a
question typed via `/aitutor <question>`, sends it to a local Python AI Engine
over HTTP, and shows the answer back in the chat.

## Repository layout (monorepo)

- `mc-mod/` — Forge 1.20.1 mod (game adapter layer). Only collects context and
  renders answers; contains no AI logic.
- `ai-engine/` — Python AI Engine. Local HTTP service with modules reserved for
  Context / Facts / Knowledge / Planner / PromptBuilder / LLM.
- `docs/` — Architecture notes and the communication contract (JSON schema)
  shared between both ends.

## End-to-end data flow (Milestone 1)

```
/aitutor <question>
  -> ClientCommand handler
  -> ContextCollector (inventory / biome / dimension / position / mod list)
  -> HttpClient (async POST http://127.0.0.1:8000/ask)
  -> Python FastAPI stub service
  -> answer / sources / confidence / next_steps
  -> in-game chat
```

## Communication contract

`POST http://127.0.0.1:8000/ask` — see `docs/contract.md` as the single source
of truth for the request/response schema shared by both ends.

## Getting started

See **`docs/env-setup.md`** for JDK 17 (Temurin) installation, `JAVA_HOME` /
`PATH` configuration, and Forge MDK notes. Quick check:

```powershell
.\scripts\setup-java.ps1
```

- `mc-mod/`: Forge 1.20.1 MDK (Forge 47.4.10) using the bundled Gradle wrapper
  (`gradlew`). Requires JDK 17 (Eclipse Temurin 17).
- `ai-engine/`: Python 3.12 with a virtual environment, FastAPI, and uvicorn.

## Roadmap

- **M1** — Mod context collection + local HTTP round-trip (Python stub).
- **M2** — Facts Engine (parse mods.toml / recipes / loot tables / tags).
- **M3** — Knowledge Engine (RAG) + Prompt Builder + DeepSeek integration.
- **M4** — Planner (progression tracking) + explainable answers.
- **M5** — GUI panel to complement/replace the chat command.
