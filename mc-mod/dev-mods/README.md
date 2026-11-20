# Mods for testing (optional)

Put Forge 1.20.1 release jars here. `build.gradle` deobfuscates every
`*.jar` in this folder and loads it in `runClient`, `runServer` and
`runGameTestServer`, with mixin refmaps remapped for the dev runtime. Jars in
this folder are not tracked.

A jar named `<name>-<version>.jar` (for example `examplemod-1.20.1-2.0.jar`)
is resolved as `<name>` at `<version>`, where `<version>` is the part after
the last `-` and must start with a digit. Rename jars that end otherwise (for
example `Botania-1.20.1-456-FORGE.jar` to `Botania-1.20.1-456.jar`).
Required dependencies of a mod go here as well.

Jars dropped into `run/mods/` are not deobfuscated, so most release mods fail
to load there in the dev runtime.

`InstalledModGameTests` generates extra GameTests when a supported test mod is
present (currently Farmer's Delight), and `GuideGameTests` generates two when
a mod with a guide in `src/main/resources/mod_guides/` is present.

Mods without an adapter or guide still load. A loaded mod with neither a guide
folder nor a line in `mod_guides/skipped.txt` fails the
`everyLoadedModHasAGuideOrIsSkipped` GameTest, so a mod added here needs one
of the two.

Jar-in-jar libraries inside a release jar are not deobfuscated, so a mod that
bundles its own library this way can fail to load in the dev runtime (Iron
Chests: Restocked fails on its bundled ResourcefulLib).
