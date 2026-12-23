# Compukters: Propulsion

**4.0 is incompatible with previous versions.** Use Compukters 0.7.0 and Propulsion 2.1,
rename thrust members from `Kn` to `Pn` and rebuild your programs.

Independent standard Liquid Thruster, Creative Thruster and Creative Vector Thruster control for Minecraft 1.21.1.

Installation, upstream versions, Guest Kotlin examples, device lifetime and development commands are maintained in the
[canonical Wiki guide](https://certifiedbadideas.github.io/Compukters/PROPULSION/).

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

Standalone `runGameTestServer` verifies Propulsion devices and Guest records. The snapshot-to-nozzle latency
probes additionally require the Compukters Sable addon (not only upstream Sable), and register when it is loaded,
as in the all-addon development stand. Standalone fixtures use the current runtime's Ctrl+C cancellation and
check competing ownership at peripheral lookup.

## Command lists (API 3.3, Compukters 0.7.0)

Creative, liquid and creative vector engines expose `setThrottleCommand(0.0..1.0)` alongside
`setThrottle`. Creative engines also expose `setThrustPercentCommand`; creative vector engines expose
`setVectorCommand`, `setThrustPnCommand` and `clearThrustOverrideCommand`. These ordinary members appear
in autocomplete without a special scope and return immutable `Command<Unit>` descriptions. Construction
validates and snapshots the arguments; it neither sends a request nor claims control. Device availability
and ownership are checked when the command executes.

```kotlin
import compukter.commands.batch
import compukter.concurrent.async

val commands = listOf(left.setThrottleCommand(0.4), right.setThrottleCommand(0.4))
val pending = async { batch(commands) }
for (result in pending.await()) result.getOrThrow()
```

`batch` applies the list in order during one server-thread delivery and returns a result per position.
A command failure does not prevent the others from running or roll back earlier effects. Reusing the
list executes it again. The group is bounded to 32 commands/4096 bytes and must fit the full configured
per-tick host-request allowance (16 commands by default). Insufficient credits in the current tick defer
the entire group. Sequential setters remain available for immediate individual calls.

## Standard liquid engines (API 3.1)

`propulsion.thrusters.LiquidThruster` supports independent ordinary single-block liquid thrusters.
Use the normal wired/named peripheral network and `LiquidThruster.named("engine")` or `all()`.
`mount()` reports the construction, offset from the computer and neutral force axis. `state()`
reports server tick, native throttle/startup, current and nominal thrust (pN), fuel ID and finite
stock/capacity (mB). Nominal thrust excludes startup, throttle and obstruction; current native thrust
is authoritative. No observation advances the engine or consumes fuel.

`setThrottle(0.0..1.0)` acquires exclusive program control. Zero clears even tiny digital commands.
Propulsion owns fuel consumption, startup, obstruction and force application. Dry engines remain
observable, with zero usable nominal thrust; the Guest program decides how to handle depletion.
`close()`, cancellation, disconnect, replacement and unload release the lease and restore native
redstone. Native redstone may therefore power an engine after program control ends. Program leases
are not serialized into ship/chunk payloads; compatible VM hibernation checkpoints restore them
through the normal peripheral identity checks. Solid, ion, vector-liquid and multiblock engines are
outside this API. Existing Creative operation IDs remain unchanged.

## Liquid burner observations (API 3.2)

`propulsion.heat.LiquidBurner.named("pump-burner").state()` reads native tick, fluid ID,
finite buffer amount/capacity in mB and whether it is burning. Bind a real Propulsion liquid burner
through the normal peripheral network. The API has no fill, ignition or heat override. Native burner
and Stirling mechanics own startup, fuel consumption and kinetic output. Unloading, replacement or
loss of reachability invalidates the exact-device handle. This permits Guest instruments to include
auxiliary burner buffers in total ship stock without synthesizing fuel.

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
