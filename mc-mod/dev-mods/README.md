# Mods for testing (optional)

Put Forge 1.20.1 release jars here. `build.gradle` deobfuscates every
`*.jar` in this folder and loads it in `runClient`, `runServer` and
`runGameTestServer`, with mixin refmaps remapped for the dev runtime. Jars in
this folder are not tracked.

A jar named `<name>-<version>.jar` (for example `examplemod-1.20.1-2.0.jar`)
is resolved as `<name>` at `<version>`. Other names are resolved as written.
Required dependencies of a mod go here as well.

Jars dropped into `run/mods/` are not deobfuscated, so most release mods fail
to load there in the dev runtime.

`InstalledModGameTests` generates extra GameTests when a supported test mod is
present (currently Farmer's Delight).
