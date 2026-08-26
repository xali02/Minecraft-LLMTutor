# MCTutor

MCTutor is an in-game AI tutor for Minecraft. Type a question with `/aitutor`,
the mod gathers what's happening in your world—inventory, biome, dimension,
position, installed mods, and recent activities—then answers via an **in-process**
DeepSeek client (currently DeepSeek-V4-Flash). The reply appears in chat.

## What's in this repo

`mc-mod/` — Forge 1.20.1 mod. Collects game context, builds the prompt, calls
DeepSeek over HTTPS, and shows the answer. No separate Python service is required.

`docs/` — Ask DTO contract (`contract.md`) and related notes.

## How it works

```
/aitutor <question>
  → ContextCollector
  → AiEngineClient (facade)
  → AnswerService → PromptBuilder → DeepSeekClient
  → chat
```

Settings live in `config/mctutor.properties` (created on first ask). Put your
API key in `deepseek.api_key`. A future in-game settings screen will edit the
same file.

## Getting started

You need **JDK 17** (Eclipse Temurin). The Forge MDK (1.20.1, Forge 47.4.10) is
bundled under `mc-mod/`.

```powershell
cd mc-mod
.\gradlew.bat runClient
```

In-game: join a world, set `deepseek.api_key` in the run `config/mctutor.properties`,
then `/aitutor what should I do next?`.

**The repo is still under construction.**
