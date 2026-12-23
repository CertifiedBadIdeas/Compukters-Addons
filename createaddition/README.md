# Compukters: Crafts & Additions

Independent NeoForge 1.21.1 integration for **Create: Crafts & Additions 1.7.2**. This build is pinned as the `addons/createaddition` Git submodule in the
Compukters workspace and depends on the public addon SDK and upstream mods, without importing other Compukters addons.
Its initial API version is **1.0** and its bounded base-mod compatibility comes from the staged SDK.

Applying a straw creates a liquid Blaze Burner. The configurator can bind and name that burner; Guest programs
select addon `createaddition` and use:

```kotlin
import createaddition.boiler.LiquidBurner

fun main() {
    val status = LiquidBurner.named("boiler_burner_1").status()
    println("Recoverable liquid: ${status.fuelAmount}/${status.fuelCapacity} mB")
    println("Already burning: ${status.burnTicks} ticks")
}
```

`LiquidBurner` uses the common typed peripheral provider API (`named`, `first`, `all`, optional/predicate forms).
`status()` is one atomic server-thread observation of amount/capacity, Create heat ordinal and remaining burning ticks.
Heat values are 0=NONE, 1=SMOULDERING, 2=FADING, 3=KINDLED and 4=SEETHING. Quantity is liquid in the tank, independently
of fuel already converted to burning time. The API is read-only and never fills, drains or extinguishes a burner.
A replaced, unloaded or disconnected burner invalidates its exact-instance handle; reacquire through the provider.
The base enforces exclusive program ownership. Active observations do not support execution hibernation.

Capability `createaddition:createaddition` version 1.0 introduces operation 0, returning the immutable four-I32
`BurnerStatus` record; `src/contract/addon.lock` is authoritative. It adds an optional addon contract without
changing the platform bundle format, existing capability IDs or VM/native ABI. Host snapshots use the standard
NeoForge fluid capability and upstream public heat/burn-time accessors; no mirrored fuel state is persisted.

## Build dependencies

Run Gradle on JDK 25 with a Java 21 toolchain. In a standalone clone, `./gradlew build` downloads
the Compukters 0.7.0 SDK and checks its SHA-256. To use an unpacked SDK such as 9.0, pass
`-PcompuktersSdkDirectory=/path/to/sdk` pointing to the directory containing `sdk.properties`.

Inside `Compukters/addons`, run `./gradlew stageAddonDevelopmentDependencies` at the Compukters
root first. The nested build selects that workspace automatically. For a different workspace,
pass `-PcompuktersWorkspace=/path/to/Compukters`. To force the published SDK in a nested build,
pass `-PcompuktersDependencyMode=release`.

To run the workspace GameTests:

```sh
./gradlew-sandbox-dev-parallel-summary stageAddonDevelopmentDependencies # Compukters root
cd addons/createaddition
./gradlew-sandbox-dev-parallel-summary check runGameTestServer
```

Gradle runs on JDK 25; Minecraft and the addon target JDK 21. Workspace sandbox builds initialize their independent
cache with the shared reflink helper. `check` validates host behavior, generated ABI lock, production archive contents
and GameTest isolation. `runGameTestServer` exercises actual fuel capabilities and Guest execution through the public
compiler/terminal/peripheral boundaries. This is a local platform check, not a universal release claim.

The [boiler SCADA project](https://github.com/CertifiedBadIdeas/Compukters/tree/dev/examples/boiler-scada) combines this addon with the separate Create addon and
uses a Redstone Port to control a kinetic battery and reversible pumps. The all-addon `addons/dev` build composes both
integrations with Crafts & Additions and Create: Connected for that stand.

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
