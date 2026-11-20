# MCTutor

MCTutor is a Forge 1.20.1 mod: an in-game AI tutor for modpacks.
`/aitutor <question>` collects your game context (inventory, biome,
dimension, position, installed mods, recent activity) and answers in chat
through an in-process DeepSeek client that can look up recipes, uses and mod
guides for the installed pack.

## Setup

You need **JDK 17** (Eclipse Temurin). The Forge MDK (1.20.1, Forge 47.4.10)
is in `mc-mod/`.

```powershell
cd mc-mod
.\gradlew.bat runClient
```

Put your DeepSeek API key in `config/mctutor.properties` of the game folder
(`run/` in the dev runtime) as `deepseek.api_key=<key>`.

## Commands

| Command | What it does |
|---|---|
| `/aitutor <question>` | Ask the tutor |
| `/mctutor export`, `/mctutor query <id>` | Export the modpack knowledge pack; show recipes and tags for an item or tag |
| `/mctutordebug` | Print the collected context JSON and prompt |

## Mod guides

Notes on how mods work, written from each mod's wiki, CurseForge page and
mcmod.cn, are in `mc-mod/src/main/resources/mod_guides/<modid>/` (one folder
per mod, with a `sources.md` of the pages used). `skipped.txt` lists the
libraries left without one. Passages for installed mods that match a question
go into `/aitutor`, which can also search the guides itself. Your own notes go
in `config/mctutor/mod_guides/<modid>/` (also with a `sources.md`).

To test with release mods in the dev runtime, put the jars in
`mc-mod/dev-mods/` (see `mc-mod/dev-mods/README.md`).

See [ARCHITECTURE.md](ARCHITECTURE.md) for the module layout.

## Tests

```powershell
cd mc-mod
.\gradlew.bat build              # JUnit tests
.\gradlew.bat runGameTestServer  # in-world GameTests
```
