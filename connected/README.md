# Compukters: Connected

[Downloads, dependencies and Kotlin example](https://certifiedbadideas.github.io/Compukters-Website/addons/connected/)

A standalone optional NeoForge addon for Create: Connected 1.3.4, Minecraft 1.21.1 and the local Compukters SDK.
It has its own Gradle module and Guest bundle;
the base mod has no dependency on Connected. This development version exposes native kinetic batteries.

Add `"connected"` to a Guest project's addons. Bind and name the native battery through the configurator.
`connected.battery.KineticBattery.named("starter").state()` reports native charge/capacity in su-ticks
(72000 per su-hour), server tick, discharge mode, actual/generated RPM, native consumed stress and whether
a program has selected a mode. `setDischarging(true)` selects native discharge; `false` selects charging.
The engine's native limits, actual network demand and finite charge remain authoritative.

Reading status is shared. Calling `release()` hands control back while keeping the handle.
Mode control overrides redstone only for the exact program-owned peripheral lease. `close()`, program exit,
network loss and reset restore ordinary native redstone without erasing charge. No charge setter is exported.
Telemetry alone permits an empty checkpoint. Look up the battery again after a reload.
Active battery control prevents execution checkpoints. Cold boot retains the persisted charge.

## Build dependencies

Run `./gradlew :connected:build` from the [repository root](../README.md). Use `-Paddon=connected` to configure just this addon.

## Native Guest Kotlin

Guest sources live in `src/contract/kotlin` and compile against the real Guest stdlib. Annotated interfaces
declare bodyless server operations; ordinary supported Guest methods may live alongside them. Snapshot
records use native `value class` declarations to retain inline representation. The SDK expands server plumbing under
`build/generated/sources/compuktersGuest/kotlin` and packages those sources with the executable `.cagb` image.
Run `generateCompuktersGuestSources` to inspect the result. Check in `src/contract/addon.lock` as ABI history;
only `updateCompuktersAddonAbiLock` changes selectors/tombstones after an intentional contract edit.
Every immediate `@GuestCall` gets an ordinary method and a typed batch command factory; `@GuestWait` may wait and is excluded.
Boundary records are inferred from signatures without an annotation. Batch results support iteration and typed lookup by command identity.
Build this version with [SDK 10.0](../README.md#select-the-sdk). Recompile older batch programs.
The generated host validates declared parameter constraints and derives command eligibility.
See the [SDK authoring guide](https://github.com/CertifiedBadIdeas/Compukters/blob/dev/docs/developers/addon-development.md).
