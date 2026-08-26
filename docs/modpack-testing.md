# Modpack / multi-mod testing guide

MCTutor must work in vanilla dev runs and in real modpacks (Create, Twilight
Forest, etc.). The mod stays **mod-agnostic**: it collects registry ids and mod
metadata; Knowledge / Retriever (M3–M4, in-process Java) interpret the pack.

## Test tiers

| Tier | Environment | Purpose |
|------|-------------|---------|
| L1 Vanilla | `gradlew runClient`, empty `run/mods/` | M1 command + in-process engine smoke test |
| L2 Dev modpack | JARs in `mc-mod/run/mods/` | Verify mod items/dimensions/biomes in context |
| L3 Real modpack | Drop `mctutor-*.jar` into launcher instance | Compatibility + performance |
| L4 Knowledge export | `/mctutor export` (M3) | Runtime recipe/tag/advancement dump |

## L1 — Vanilla (default)

```powershell
cd mc-mod
.\gradlew.bat runClient
```

On first ask, the client creates `run/config/mctutor.properties`. Set
`deepseek.api_key`, then in a world:

- `/mctutordebug` — logs serialized context JSON to `run/logs/latest.log`
- `/aitutor 我下一步做什么` — in-process DeepSeek call

## L2 — Dev modpack (Create, Twilight Forest, …)

1. Download **Forge 1.20.1** builds of target mods (must match Forge 47.x).
2. Copy mod JARs into:

   ```
   mc-mod/run/mods/
   ```

   Example layout:

   ```
   mc-mod/run/mods/
     create-1.20.1-*.jar
     twilightforest-1.20.1-*.jar
     jei-1.20.1-forge-*.jar
   ```

3. Start the client again with `gradlew runClient`.
4. Verify in logs or via `/mctutordebug`:
   - `context.mods` includes `create`, `twilightforest`
   - Inventory shows ids like `create:andesite_alloy`
   - In TF dimension, `context.dimension` reflects the mod dimension id

### Common issues

| Symptom | Likely cause |
|---------|----------------|
| Game crashes on launch | Mod MC/Forge version mismatch |
| Mod missing from `context.mods` | JAR not in `run/mods/` or failed to load |
| `deepseek.api_key is not configured` | Empty key in `config/mctutor.properties` |
| DeepSeek timeout / HTTP error | Network, key, or `timeout_seconds` too low |

## L3 — Real modpack instance

1. Build the mod:

   ```powershell
   cd mc-mod
   .\gradlew.bat build
   ```

2. Copy `mc-mod/build/libs/mctutor-*.jar` into the instance `mods/` folder.
3. Launch the pack from CurseForge / Prism Launcher.
4. Ensure `config/mctutor.properties` has a valid API key, then `/aitutor <question>`.

## L4 — Knowledge export (M3)

Offline JAR parsing of `mods/*.jar` is **not** the plan. Export runtime data
from the game (`/mctutor export`) so datapack / KubeJS overrides are included.
See the project plan for exporter details.

Ask DTO shape: `docs/contract.md`.

## Optional: Gradle-managed dev mods

For reproducible versions you can add CurseMaven entries in `mc-mod/build.gradle`.
For day-to-day work, copying JARs into `run/mods/` is simpler.

```groovy
repositories {
    maven { url = 'https://cursemaven.com' }
}
dependencies {
    runtimeOnly fg.deobf("curse.maven:create-XXXX:YYYY")
}
```

Replace `XXXX:YYYY` with the CurseMaven slug for the exact Create build.
