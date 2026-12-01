# Compukters: Create

Independent kinetics, programmable pumps and clutches, Stock Ticker logistics boiler and fluid tank integration for Minecraft 1.21.1.

Installation, upstream versions, Guest Kotlin examples, device lifetime and development commands are maintained in the
[canonical Wiki guide](https://certifiedbadideas.github.io/Compukters/CREATE/).

See [addon versioning](https://certifiedbadideas.github.io/Compukters/ADDON-DEVELOPMENT/#first-party-addon-versions)
for the independent `x.y` API/update version and Compukters target line in production JAR names. For combined
Create/Sable/Propulsion and Aeronautics development, use the
[all-addon stand](https://certifiedbadideas.github.io/Compukters/DEV-STAND/).


## Build dependencies

Local co-development explicitly uses `compuktersDependencyMode=workspace`. In the pinned main workspace,
run `./gradlew stageAddonDevelopmentDependencies` in Compukters first, then build this addon with `./gradlew build`.
For a separate checkout, pass `-PcompuktersWorkspace=/path/to/Compukters`.

To build without the main sources, use `./gradlew build -PcompuktersDependencyMode=release`.
This downloads the exact public GitHub SDK selected by `compuktersRelease`, verifies its SHA256 and uses
its local file repository. No GitHub token or external Compukters Maven service is needed.
An unpacked SDK can be supplied with `-PcompuktersDependencyMode=release -PcompuktersSdkDirectory=/path/to/sdk`.
The downloadable SDK is available starting with Compukters 0.5.1.
There is no automatic fallback between source and released dependencies.

Only pushed version tags publish this addon. Its release contains the production JAR, named development JAR,
Guest API bundle and SHA256 inventory. Ordinary commits produce no GitHub Releases.

## Fluid tank observations (API 2.2)

`create.fluids.FluidTank.named("fuel").state()` returns the native server tick, fluid registry ID
(empty string when empty), amount and capacity in millibuckets, and multiblock block count.
Every segment resolves the same controller. Capacity comes from the native fluid capability,
including compatible tank subclasses. Active boilers retain the separate `create.boiler.Boiler`
contract. Reshaping, replacement, unloading or loss of reachability invalidates an old handle.
This API reads stock; it never fills tanks, loads chunks or pumps fluid.

## Train stations (API 3.2)

Name a Create Train Station with the Peripheral Configurator. A Guest project with addon
`create` can read `TrainStation.named("platform").state()` from `create.trains`. Each sample
contains the server tick, track connection, Create station name, and the UUID and display
name of the present or approaching train. Only a train stopped at this station reports
`present`. Approaching follows Create's native imminent-train query. An unlinked station
reports `trackConnected == false`. With no visible train both flags are false and both train
strings are empty. A disconnected or replaced peripheral handle expires.

The [station loading example](examples/station-loading/src/main.kt) uses a normally disengaged
programmable clutch to drive a belt. Bind and name the station `platform` and the clutch
`loader`. For a board, place a Display Link on the computer and select **Computer text**.
Import the [Guest project](examples/station-loading), or compile its source as `station-loading`
in an addon-enabled terminal. Run it without arguments to print train names and UUIDs with
the clutch untouched. Stop it, then run `station-loading <cargo-train-uuid>` to enable loading.
The program samples every five game ticks. It engages the clutch only while the matching
UUID is present and disengages it on departure. Renaming a train preserves its identity.

## Native Guest Kotlin

Guest sources live in `src/contract/kotlin` and compile against the real Guest stdlib. Annotated interfaces
declare bodyless server operations; ordinary supported Guest methods may live alongside them. Snapshot
records use native `value class` declarations to retain inline representation. The SDK expands server plumbing under
`build/generated/sources/compuktersGuest/kotlin` and packages those sources with the executable `.cagb` image.
Run `generateCompuktersGuestSources` to inspect the result. Check in `src/contract/addon.lock` as ABI history;
only `updateCompuktersAddonAbiLock` changes selectors/tombstones after an intentional contract edit.
Every immediate `@GuestCall` gets an ordinary method and a typed batch command factory; `@GuestWait` may wait and is excluded.
Boundary records are inferred from signatures without an annotation. Batch results support iteration and typed lookup by command identity.
SDK 0.9 uses command ABI 2; older batch programs must be recompiled.
The generated host validates declared parameter constraints and derives command eligibility.
See the [SDK authoring guide](https://github.com/CertifiedBadIdeas/Compukters/blob/dev/docs/developers/addon-development.md).

API 3.0 requires the explicit starting index in `StockSnapshot.findItem(itemId, fromIndex)`; use `0` to search the entire snapshot.
