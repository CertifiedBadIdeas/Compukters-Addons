# Compukters: Connected

A standalone optional NeoForge addon for Create: Connected 1.3.4, Minecraft 1.21.1 and the local Compukters SDK.
It has its own repository, independent Gradle build and Guest bundle;
the base mod has no dependency on Connected. This development version exposes native kinetic batteries.

Add `"connected"` to a Guest project's addons. Bind and name the native battery through the configurator.
`connected.battery.KineticBattery.named("starter").state()` reports native charge/capacity in su-ticks
(72000 per su-hour), server tick, discharge mode, actual/generated RPM, native consumed stress and whether
this program has selected a mode. `setDischarging(true)` selects native discharge; `false` selects charging.
The engine's native limits, actual network demand and finite charge remain authoritative.

Mode control overrides redstone only for the exact program-owned peripheral lease. `close()`, program exit,
network loss and reset restore ordinary native redstone without erasing charge. No charge setter is exported.
An unused host, or one whose battery handles have all been closed, supports an empty checkpoint so installing
Connected does not interrupt unrelated running programs during unload or ship transfer. Active battery
sessions remain unsupported: capture rejects them and cold boot retains the native battery's persisted charge.

## Build dependencies

Run Gradle on JDK 25 with a Java 21 toolchain. In a standalone clone, `./gradlew build` downloads
the Compukters 0.7.0 SDK and checks its SHA-256. To use an unpacked SDK such as 9.0, pass
`-PcompuktersSdkDirectory=/path/to/sdk` pointing to the directory containing `sdk.properties`.

Inside `Compukters/addons`, run `./gradlew stageAddonDevelopmentDependencies` at the Compukters
root first. The nested build selects that workspace automatically. For a different workspace,
pass `-PcompuktersWorkspace=/path/to/Compukters`. To force the published SDK in a nested build,
pass `-PcompuktersDependencyMode=release`.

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
