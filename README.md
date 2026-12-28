# Compukters Addons

[Website](https://certifiedbadideas.github.io/Compukters-Website/) · [Downloads](https://certifiedbadideas.github.io/Compukters-Website/#downloads) · [Addon catalog](https://certifiedbadideas.github.io/Compukters-Website/#addons)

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

## Device control with SDK 10.0

Build these sources with the local SDK until a release includes the new contract.
Use `CompuktersAddonRegistry.registerShared` for devices that support concurrent observation.
Mark each immediate `@GuestCall` that takes lasting control with `@Controlled` and pass the
computer context as the final argument to the generated host factory. Both ordinary
calls and batched commands use the same host check. Put hardware cleanup in the
endpoint's release callback. Ordinary independent operations need no annotation.

A read inside `first` or `filter` leaves other programs free to control that device.
A successful controlled command inside a predicate keeps control even if the predicate
returns false. Call `release()` to hand control back and keep observing, or queue
`releaseCommand()` in a batch. For devices with `close()`, closing invalidates all aliases. Older exclusive registrations keep their old behavior.

## History

The import preserves the original Git commits of all eight addons at Compukters revision `586c90e50`. Earlier releases remain in their original repositories.

## Release a collection

Run ./release --dry-run from a clean checkout with Python 3.11+ and authenticated GitHub CLI. It reads all published collection manifests. The first collection includes every module. Later collections include only modules with a higher two-part addonVersion and a nonempty releases/<version>.md in their directory. Changes to a module's src, build.gradle.kts or gradle.properties require a version bump. For changes to shared build logic or the upstream Orbitalis pin, bump affected modules explicitly.

Run ./release and type the proposed vYYYY.MM.N to create an annotated local tag. N starts at 1 each UTC month. Push the exact tag separately after reviewing the plan. Manual Actions runs take a proposed tag and only produce a preview. The tag workflow builds selected modules using the published SDK, checks both JARs against the Guest bundle and publishes through a GitHub draft. Rerun a failed workflow to resume a draft.

Install the production JAR for each desired addon. Named development JARs and standalone Guest bundles are for developers. Each release.json records the source revision, target versions, dependencies, per-module notes and binary checksums. checksums.sha256 also covers the manifest and notes.

## Website catalog

After publication, the release workflow calls **Update addon catalog**. It verifies files across all
published collections and updates only `addons.json` on the separate `catalog` branch. Run this
workflow manually on main to repair or refresh the feed without creating a tag or a release.
For a local preview run `python3 -B tools/catalog.py` with an authenticated GitHub CLI.
