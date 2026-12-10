# Abyss Core: optional performance mods

Installed in the local development profile `run/mods`. They are not required dependencies of the Abyss Core JAR or save.

- [Sodium 0.8.13](https://modrinth.com/mod/sodium/version/uMOpc5uV)
- [Lithium 0.15.4](https://modrinth.com/mod/lithium/version/DDUrRVCA)
- [FerriteCore 7.0.3](https://modrinth.com/mod/ferrite-core/version/x7kQWVju)
- [ImmediatelyFast 1.6.15](https://modrinth.com/mod/immediatelyfast/version/EJzmEPZV)

All four local files were verified against primary-file SHA-512 published by Modrinth for the exact NeoForge 1.21.1 releases. Chunks3 beta.12's own Lithium overrides were active in the boot log; no overrides were removed. The Chunks3 options, render distance, LOD settings, original world and other profiles were left as-is. Mods can be removed from this profile by moving just these four jars out of `run/mods`.

Compatibility smoke: Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21 / Abyss Core dev.17 / Chunks3 beta.12. Loaded a copy of the user's world, flew through the cloud elevations, observed near cubes and distant terrain being received/drawn. This was not an FPS benchmark.
