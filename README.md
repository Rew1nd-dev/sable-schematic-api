# Sable Photomancy

Language: English | [简体中文](README.zh-CN.md)

**Capture form. Preserve memory. Project reality.**

Sable Photomancy is a standalone blueprint mod built around capturing structures with a camera, preserving them on film, and projecting their blueprints back into the world. It also provides blueprint editing, material handling, placement tools, and compatibility hooks for Sable sub-levels and supported contraptions.

The public API is still evolving and does not promise long-term binary stability yet.

## Features

- Save and load Sable sub-level blueprints.
- Save blocks, block entities, regular entities, and Create contraption entities.
- Provide block mapper, entity mapper, and global blueprint event extension points.
- Provide OP-only commands for saving and loading blueprints.
- Provide an LDLib2-powered `sable_schematic_api:blueprint_tool` in-game tool.
- Create compatibility:
  - Remaps contraption entity `Contraption.Anchor` data.
  - Saves and restores Super Glue through sidecar data.
- Simulated Project compatibility:
  - Saves and restores swivel-bearing / plate connections.
  - Saves and restores rope-winch / rope-connector rope strands.
  - Reuses Physics Staff persisted locks for the blueprint tool's static sub-level mode.
  - Skips temporary launched plunger entities to avoid saving invalid runtime state.

## Versions And Dependencies

Required runtime dependencies:

- Minecraft `1.21.1`
- NeoForge `21.1.228+`
- Sable `1.1.3+`
- LDLib2 `2.2.17+`

Optional compatibility dependencies:

- Create `6.0.10+`
- Simulated Project `1.1.3+`
- Create: Copycats+ `3.0.4+`
- Create: Aviate `0.1.0-beta+`
- Drive By Wire `0.2.7+`

Compatibility mappers and events are only registered when the corresponding optional mod is loaded.

## Usage

OP commands:

```text
/sablebp save <pos> <radius> <name>
/sablebp load <name>
```

Command-created blueprints are stored in the world directory under `sable_blueprints/<name>.nbt`.

In-game tool:

```text
/give @p sable_schematic_api:blueprint_tool
```

- Hold the tool and left click to select the start and end points.
- Shift + left click clears the current selection and selected load blueprint.
- Press Tab while holding the tool to open the blueprint UI.
- Save exports the selected area to the client-side `Sable-Schematics/<name>.nbt` folder.
- Select a local blueprint in the UI, then right click to upload it to the server and place it at the look target.

Tool-based saving and loading also require OP permission, and the player must be holding the blueprint tool.

### Premade Film

`sable_schematic_api:premade_film` is a consumable, material-free placement item for datapack rewards and admin tools. It is separate from the camera/manuscript/printer/projector workflow, has no recipe, and stacks to 64. Only its target resource id is stored, not the blueprint bytes.

Export a blueprint normally, then put the compressed `.nbt` file in a server datapack:

```text
data/example/sable_schematics/ships/frigate.nbt
```

After enabling the pack or running `/reload`, obtain a film using an OP command:

```mcfunction
/sablebp premade give example:ships/frigate
/give @s sable_schematic_api:premade_film[sable_schematic_api:premade_film_target="example:ships/frigate"]
```

- Main-hand right-click places at the server-side look target within normal block interaction reach (or the ray endpoint when aiming into air). The existing placement plan normalizes the basis body's orientation and preserves relative body poses, including its legacy-blueprint fallback. No terrain/collision scan is performed.
- Survival players can use assigned films without OP. A successful placement consumes one film, except in Creative, with a 20-tick cooldown. Failed reads/validation do not consume film; recoverable placement warnings still consume one when bodies have been placed.
- In Creative with OP level 2, sneak-right-click opens the searchable catalog. Selecting or clearing changes the entire held stack and closes only after server confirmation. The refresh button reloads the names; blueprint contents are only read when placing.
- The id is a live datapack reference: replacing its resource and running `/reload` changes what existing films place. Removing it makes placement fail without consumption. Both existing `root_bounds` and newer `canonical_bound` blueprints use the current format version.
- Server config `premadeFilm.maxBlueprintBytes` defaults to 16 MiB compressed; `maxNbtBytes` defaults to a separate 256 MiB NBT heap accounting budget. The editor transfers at most 4096 ids within a 512 KiB estimated id budget; larger catalogs report an error instead of truncating. Commands and placement still work for those resources.

## Build Prerequisites

- JDK 21.
- Git.
- The Gradle wrapper is included, so clean clones can use `./gradlew` or `./gradlew.bat`.
- For development, use NeoForge `21.1.248`, Sable `2.0.6` and Create `6.0.10-280` as configured in Gradle. Put the following jars in `libs/` (rename the Aeronautics bundle as shown; it includes Simulated and Offroad). Keep only one version of each mod there.

```text
libs/create-aeronautics-1.3.3.jar
libs/create_aviate-0.1.0-beta.jar
libs/createdieselgenerators-1.21.1-1.3.15.jar
libs/dashpanels-2.1+neoforge1.21.1.jar
libs/struts-1.3.1.jar
libs/copycats.jar
libs/drivebywire-0.2.7.jar
```

Top-level jars in `libs/` are available when compiling and running `runClient`, `runServer` and `runGameTestServer`. Keep compile-only integrations in `compileOnlyLibs/`. Neither directory is bundled in the release. Players do not need Aviate to use Photomancy.

## Tests and Build

```powershell
./gradlew.bat test
./gradlew.bat runGameTestServer
./gradlew.bat build
```

`test` runs JUnit. `runGameTestServer` runs the Minecraft integration suite in `build/gametest/`. `build` includes JUnit but does not start Minecraft. No test profile or dependency overrides are needed.

Place both suites in `src/test/java`. Use `*Test.java` for JUnit and `*GameTests.java` for GameTest. Shared Minecraft helpers belong in the `gametest` package. See the [Aviate test notes](docs/aviate-compat.md).

Generate Javadocs:

```powershell
./gradlew.bat javadoc
```

## Developer API

Public API package:

```text
dev.rew1nd.sableschematicapi.api.blueprint
```

Main extension points:

- `SableBlueprintBlockMapper`: modify or clear block entity NBT, then restore runtime state after loading.
- `SableBlueprintEntityMapper`: modify, skip, or restore entity NBT.
- `SableBlueprintEvent`: store global sidecar data for cross-block, cross-entity, or manager-owned state.
- `BlueprintSaveSession` / `BlueprintPlaceSession`: expose blueprint-local references, sub-level UUID mappings, block position mappings, and UUID allocation.

Developer documentation is currently maintained in source Javadocs to keep it close to the draft API.

## Known Limitations

- Current blueprints mainly save Sable sub-level contents. Regular root-world blocks are not part of the same reference mapping.
- Rotation and mirroring are not exposed as stable features yet. Existing compatibility behavior mainly assumes translation.
- Blueprint NBT format is currently v1 and does not support legacy plot payloads.
- Optional compatibility depends on the runtime NBT / API structure of the targeted mod versions and may change with upstream updates.

## License

Unless otherwise stated, this repository's source code is licensed under the [MIT License](LICENSE.md).

You may use, copy, modify, distribute, sublicense, or include this mod in modpacks under the terms of the MIT License. Please do not impersonate Sable, Sable Photomancy, or an official compatibility build.

Third-party dependencies and jars placed under `libs/` are not covered by this project's source license. Follow their own licenses and distribution terms.
