# Compukters Addons

Official integrations for Compukters on Minecraft 1.21.1 and NeoForge. Each module builds a separate mod and keeps its release version in its own `gradle.properties`.

## Build one addon

Use JDK 25 for Gradle and install a Java 21 toolchain. Run commands from this directory.

```sh
./gradlew :create:build
./gradlew -Paddon=create :create:build
```

The first command keeps every module visible to the IDE. The second configures only Create, which avoids preparing the other Loom environments. Neither command needs Orbitalis. Find the resulting mod in `create/build/libs/`.

| Project | Integration |
| --- | --- |
| [create](create/) | Create |
| [createaddition](createaddition/) | Create Crafts & Additions |
| [connected](connected/) | Create Connected |
| [sable](sable/) | Sable |
| [propulsion](propulsion/) | Propulsion |
| [cosmonautics](cosmonautics/) | Cosmonautics |
| [aeronautics](aeronautics/) | Aeronautics |
| [orbitalis](orbitalis/) | Orbitalis |

## Build all addons

Supply a named Orbitalis 0.2.0 development JAR with the ship transfer API, or use its source checkout. Relative paths start at the repository root.

```sh
./gradlew build -PorbitalisDevJar=/path/to/orbitalis-development-mod.jar
./gradlew build -PorbitalisCheckout=/path/to/Orbitalis
```

The root enables parallel execution. Use `--max-workers=3` on a memory-constrained machine. For a full IDE import put the Orbitalis property in local Gradle user settings.

## Select the SDK

The default build downloads and checks the SDK from the Compukters release selected by `compuktersRelease` in the root properties. To test an unpacked SDK, pass `-PcompuktersSdkDirectory=/path/to/sdk` pointing to the directory containing `sdk.properties`. To develop against core sources, first run `./gradlew stageAddonDevelopmentDependencies` in Compukters, then pass `-PcompuktersWorkspace=/path/to/Compukters` here.

The SDK packages each Guest contract as `META-INF/compukters/addons/<module>.cagb` inside the mod JAR. Keep the module name stable. Only run `:create:updateCompuktersAddonAbiLock` or its equivalent after an intentional ABI change.

## History

The import preserves the original Git commits of all eight addons at Compukters revision `586c90e50`. Earlier releases remain in their original repositories.

## Release one addon

Update the module's `addonVersion` and add a nonempty `<module>/releases/<version>.md` with that addon's player-facing changes. For example, `create/v3.2` selects Create 3.2. The tag must match the two-part module version. Do not reuse published tags.

Run **Release one addon** manually with this tag as input to build a downloadable preview from the selected ref. Manual runs never publish. A tag push builds only the selected module with the published SDK, validates both JARs against the Guest bundle and publishes a GitHub release. The Orbitalis job checks out its pinned upstream source automatically. Update that revision when changing the supported upstream API.

Rerun the workflow to resume an interrupted draft. Published releases are left intact. The production JAR goes in the mods directory. The named development JAR and standalone Guest bundle are for developers. The SHA-256 inventory covers these three assets.
