# Environment setup (Milestone 1)

This guide covers the prerequisites for the MCTutor monorepo: **JDK 17 (Eclipse
Temurin)** for `mc-mod/`. Forge MDK 1.20.1 (Forge 47.4.10) is already checked
into `mc-mod/`. The AI engine runs in-process inside the mod (no Python).

## Quick verify

From the repository root in PowerShell:

```powershell
.\scripts\setup-java.ps1
```

Expected output includes `openjdk version "17.x"` and a successful
`gradlew --version` run under `mc-mod/`.

## JDK 17 — Eclipse Temurin (Windows)

Forge 1.20.1 requires **Java 17**. Use Eclipse Temurin (Adoptium), not a newer
JDK.

### Option A — winget (recommended)

```powershell
winget install --id EclipseAdoptium.Temurin.17.JDK `
  --accept-package-agreements --accept-source-agreements
```

The MSI installer sets machine-level environment variables:

| Variable   | Typical value |
|------------|---------------|
| `JAVA_HOME` | `C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot` |
| `PATH`     | `%JAVA_HOME%\bin` appended |

**Restart your terminal** (or IDE) after installation so the new variables
take effect.

### Option B — manual install

1. Download **Temurin 17 (JDK)** for Windows x64 from
   [adoptium.net](https://adoptium.net/temurin/releases/?version=17).
2. Run the installer (MSI or `.zip`). Note the install directory, e.g.
   `C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot`.
3. Set environment variables (System or User):

   - `JAVA_HOME` → JDK root folder (no trailing `\bin`).
   - Add `%JAVA_HOME%\bin` to `PATH`.

   PowerShell (current user, persistent):

   ```powershell
   [Environment]::SetEnvironmentVariable(
     "JAVA_HOME",
     "C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot",
     "User"
   )
   $path = [Environment]::GetEnvironmentVariable("Path", "User")
   if ($path -notlike "*%JAVA_HOME%\bin*") {
     [Environment]::SetEnvironmentVariable(
       "Path", "$path;%JAVA_HOME%\bin", "User"
     )
   }
   ```

4. Open a **new** terminal and run:

   ```powershell
   java -version
   ```

   You should see `openjdk version "17.x"` and `Temurin` in the output.

### Troubleshooting Java

| Symptom | Fix |
|---------|-----|
| `'java' is not recognized` | `JAVA_HOME` or `PATH` not set; restart terminal after install. |
| Wrong Java version (e.g. 21) | Ensure `%JAVA_HOME%\bin` appears **before** other JDK entries in `PATH`. |
| Gradle fails with Java version error | Confirm `java -version` reports 17 in the same shell used for `gradlew`. |

## Forge MDK — `mc-mod/`

The Forge **1.20.1** MDK (Forge **47.4.10**) lives in `mc-mod/`. It includes
the Gradle wrapper (`gradlew` / `gradlew.bat`); you do **not** need a global
Gradle install.

Key files:

- `mc-mod/gradlew.bat` — run Gradle on Windows
- `mc-mod/gradle.properties` — `minecraft_version=1.20.1`, `forge_version=47.4.10`
- `mc-mod/build.gradle` — Forge Gradle plugin configuration

First-time Gradle use downloads dependencies (Gradle distribution, Minecraft
assets, mapped sources). This can take several minutes.

```powershell
cd mc-mod
.\gradlew.bat --version    # verify JDK + wrapper
.\gradlew.bat runClient    # launch dev client (later milestones)
```

To re-download the MDK manually (e.g. on another machine without git history):

```powershell
$url = "https://maven.minecraftforge.net/net/minecraftforge/forge/1.20.1-47.4.10/forge-1.20.1-47.4.10-mdk.zip"
Invoke-WebRequest -Uri $url -OutFile "$env:TEMP\forge-mdk.zip"
Expand-Archive -Path "$env:TEMP\forge-mdk.zip" -DestinationPath "$env:TEMP\forge-mdk"
Copy-Item -Path "$env:TEMP\forge-mdk\*" -Destination mc-mod -Recurse -Force
```

## AI engine config

After the first `/aitutor` (or on first `EngineConfig.load()`), the game writes
`config/mctutor.properties` under the run / game directory. Set:

```properties
deepseek.api_key=sk-...
```

## Checklist

- [ ] `java -version` → Temurin 17
- [ ] `echo $env:JAVA_HOME` → JDK 17 install path
- [ ] `cd mc-mod; .\gradlew.bat --version` → Gradle 8.x, JVM 17
- [ ] `config/mctutor.properties` has a valid `deepseek.api_key`
