# urbunia - agent notes

NeoForge 1.21.1 worldgen mod that overlays infinite procedural cities/towns/suburbs on vanilla overworld terrain. Java 21, NeoForge 21.1.268, Parchment 2024.11.17, Gradle 9.2.1, ModDevGradle 2.0.148. Mod id `urbunia`, group `dev.elfi`. The Java side has the pure generator port with golden tests, an in-game overlay feature with per-column road/lot grading, and flat building-footprint previews; real 3D buildings and data-driven registries are still pending.

## Commands (Windows PowerShell; CI uses Linux `./gradlew`)
- `.\gradlew.bat build` - compile + jar. This is exactly what CI runs (`.github/workflows/build.yml`, JDK 21).
- `.\gradlew.bat runClient` / `runServer` - dev game.
- `.\gradlew.bat runData` - datagen into `src/generated/resources/`; succeeds with no providers.
- `.\gradlew.bat runGameTestServer` - runs registered gametests; crashes by design when none exist.
- `.\gradlew.bat test` - runs the pure generator JUnit tests against committed golden TSV vectors in `src/test/resources/golden/`. Add NeoForge gametests under the `urbunia` namespace (`neoforge.enabledGameTestNamespaces` is already set) and run them with `runGameTestServer`.

## Project-specific quirks
- Metadata source is `src/main/templates/META-INF/neoforge.mods.toml`; `${...}` placeholders come from `gradle.properties` and are expanded by `generateModMetadata`. Never edit the generated copy under `build/generated/sources/modMetadata`.
- `mod_id` in `gradle.properties` must stay in sync with `urbunia.MODID` / `@Mod`.
- `src/main/resources/` exists with `pack.mcmeta` and `data/urbunia/`; `src/generated/resources` is also a resource root. Generated JSON there is not ignored and should be committed.
- The in-game overlay is the `urbunia:city_overlay` placed feature, run in `top_layer_modification` via `data/urbunia/neoforge/biome_modifier/add_city_overlay.json`. It runs once per chunk and only writes that chunk; `CityRuntime` + `MinecraftTerrain` provide per-level vanilla base-height sea/land queries to the pure `dev.elfi.gen` core.
- `ChunkGeneratorMixin` (`dev.elfi.mixin`) checks `CityRuntime.isUrbanChunk`. For urban chunks it calls `CityBiomes.apply` at `applyBiomeDecoration` HEAD: the `urbunia:city_surface` biome (empty features/spawners/carvers) replaces only the above-surface biome quads, leaving underground biomes intact. Vanilla surface features then skip through their `minecraft:biome` filters, while underground features continue. `StructureStartMixin` skips only `SURFACE_STRUCTURES` pieces in urban chunks; underground structures/ores remain. `urbunia:city_overlay` still paints the layout at `top_layer_modification`.
- Root class is `src/main/java/dev/elfi/urbunia.java`: lowercase class in package `dev.elfi`. A `dev.elfi.urbunia` package cannot coexist with it (`javac: class ... clashes with package of same name`). Put new code in e.g. `dev.elfi.gen` / `dev.elfi.city`, or rename the root class first.
- Keep `build/`, `run/`, and IDE folders out of git; `.gitignore` already covers them.

## Non-negotiable generation model
- Additive overlay on vanilla terrain/biomes, not a replacement chunk generator.
- Everything is a pure deterministic function of seed + coordinates. Caches are allowed only as optimizations; dropping them or changing chunk load/query order must not change output.
- Roads/highways must form one connected network across chunks. Settlements snap to one global street lattice and inter-settlement roads meet those lattice nodes. Do not generate isolated road pieces or scatter schematics.
- Queries are local: inspect only bounded macro cells/spatial bins around the point, never the whole world or already-generated chunks.
- Plots/lots are the contract for the future building stage: the lot record already has zone, footprint shape, front/side/depth, orientation, and an arbitrary polygon hugging the road-facing boundary. Extend it with style/height rather than replacing it. Buildings are generated later from these parameters; they are not loaded from schematics.
- The prototype is 2D (one tile per horizontal column); it has no Y/vertical logic or Minecraft terrain-height/biome integration yet. Those still need to be added on top of vanilla worldgen.
- Wall/floor detection needs neighbor samples: the reference samples a 3-tile margin and applies a 3x3 thickness filter. When generating a chunk, sample padding around it or resolve footprints analytically; a block cannot decide wall/floor alone.
- Preserve order independence: `Streets.locate` has a `safe` 3x3 convexity check specifically so its cached fast path cannot depend on evaluation order.
- The reference's Maps and scratch buffers are single-threaded. Minecraft chunk generation is concurrent, so ported state must be per-thread, immutable, or synchronized.
- When porting hashes/noise, keep 32-bit overflow semantics and treat hashes as unsigned; `java.util.Random` is not an equivalent substitute.

## Reference prototype (untracked, not shippable): `.map-gen-tile-[claude-fable-5.2-max]/`
TypeScript/React/Vite map visualizer. Read it for the algorithm, then port to Java; it is not part of the Gradle build or the mod jar.
- `src/gen/noise.ts` - seeded 32-bit hash + Perlin; all randomness derives from `(seed, x, y)`.
- `src/gen/macro.ts` - 448-tile region cells, settlement tiers (hamlet/village/town/city), inter-settlement highways/main roads/lanes, spatial bins.
- `src/gen/streets.ts` - one warped global street lattice (28-tile spacing), block zones (suburb/inner/centre/industrial), plots/lots, footprint shapes, `locate`.
- `src/gen/world.ts` - point-to-tile resolution: roads, pavements, plots, buildings, LOD summaries.
- `src/gen/tiles.ts` - tile ids/names/colors and 8 variants.
- `src/components/MapView.tsx`, `src/App.tsx` - sampling/LOD and demo UI (`window.cadastre`).
- Prototype axes: x/y are the horizontal plane and z is zoom. Minecraft uses X/Z horizontally and Y vertically; remap explicitly.
- Run only inside that folder: `npm install`, `npm run dev`; typecheck with `npx tsc --noEmit`. In PowerShell the `[ ]` in the folder name are globs - quote paths or use `-LiteralPath`.
