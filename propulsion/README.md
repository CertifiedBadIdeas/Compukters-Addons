# Compukters: Propulsion

[Downloads, dependencies and Kotlin example](https://certifiedbadideas.github.io/Compukters-Website/addons/propulsion/)

**4.0 is incompatible with previous versions.** Use Compukters 0.7.0 and Propulsion 2.1,
rename thrust members from `Kn` to `Pn` and rebuild your programs.

## Thrusters in 4.1

Import devices from `propulsion.thrusters`. Bind an engine with the configurator, then use
`named("main")` or `all()`. Every type supports `state()`, `setThrottle(0.0..1.0)` and `close()`.

| Propulsion block | Guest type | Additional controls and telemetry |
|---|---|---|
| Thruster | `LiquidThruster` | Fluid ID, mB, nominal thrust and `width()` |
| Solid Fuel Thruster | `SolidFuelThruster` | Fuel item ID and remaining burn ticks |
| Ion Thruster | `IonThruster` | Stored energy and capacity in FE |
| Vector Thruster | `VectorThruster` | FE and `setVector(x, y)` |
| Liquid Vector Thruster | `LiquidVectorThruster` | Fluid and `setVector(x, y)` |
| Creative Thruster | `CreativeThruster` | `setThrustPercent(1..100)` |
| Creative Vector Thruster | `CreativeVectorThruster` | Steering and temporary thrust override |
| Single RCS Thruster | `RcsThruster` | Nozzle 0 |
| Full RCS Thruster | `RcsThruster` | Nozzles 0 through 3 |

```kotlin
import propulsion.thrusters.LiquidVectorThruster
import propulsion.thrusters.RcsThruster

fun main() {
    val main = LiquidVectorThruster.named("main")
    val trim = RcsThruster.named("trim")
    try {
        main.setVector(0.125, -0.25)
        main.setThrottle(0.5)
        trim.setNozzle(0, 0.25)
        println(trim.nozzle(0).forceX)
        readln()
    } finally {
        trim.close()
        main.close()
    }
}
```

Vector coordinates range from -1.0 to 1.0 along each local axis. Read target and current
coordinates separately while the nozzle moves. The four new non-RCS engines share
`EngineState`. Fields for absent hardware are zero or an empty fuel ID. Propulsion controls
combustion, energy drain and startup. A throttle command does not replenish fuel.

For RCS, `setThrottle` sets every nozzle. `setNozzle(index, throttle)` changes one and
leaves the others alone. Use `state().nozzleCount` before selecting an index. `mount()`
reports the offset and nozzle 0 axis. `nozzle(index)` reports the individual force axis,
throttle, firing flag and thrust in pN. The lease covers the whole block.

For native liquid, ion and creative multiblocks, bind any member to control the assembly.
The controller is the peripheral identity and the reference position for mount offsets.
Read the side length through `LiquidThruster.width()` or `state().width` on ion and creative
engines. A single block has width 1.

Installation, upstream versions, Guest Kotlin examples, device lifetime and development commands are maintained in the
[canonical Wiki guide](https://certifiedbadideas.github.io/Compukters-Website/docs/nightly/PROPULSION/).

See [addon versioning](https://certifiedbadideas.github.io/Compukters-Website/docs/nightly/ADDON-DEVELOPMENT/#first-party-addon-versions)
for the independent `x.y` API/update version and Compukters target line in production JAR names. For combined
Create/Sable/Propulsion and Aeronautics development, use the
[all-addon stand](https://certifiedbadideas.github.io/Compukters-Website/docs/nightly/DEV-STAND/).


## Build dependencies

Run `./gradlew :propulsion:build` from the [repository root](../README.md). Use `-Paddon=propulsion` to configure just this addon.

Standalone `runGameTestServer` verifies Propulsion devices and Guest records. The snapshot-to-nozzle latency
probes additionally require the Compukters Sable addon (not only upstream Sable), and register when it is loaded,
as in the all-addon development stand. Standalone fixtures use the current runtime's Ctrl+C cancellation and
check that contenders can read the engine while only its controller can drive it.

## Command lists (API 3.3, Compukters 0.7.0)

All engines expose `setThrottleCommand(0.0..1.0)` alongside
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

`propulsion.thrusters.LiquidThruster` supports ordinary liquid thrusters and their multiblocks.
Use the normal wired/named peripheral network and `LiquidThruster.named("engine")` or `all()`.
`mount()` reports the construction, offset from the computer and neutral force axis. `state()`
reports server tick, native throttle/startup, current and nominal thrust (pN), fuel ID and finite
stock/capacity (mB). Nominal thrust excludes startup, throttle and obstruction; current native thrust
is authoritative. No observation advances the engine or consumes fuel.

`setThrottle(0.0..1.0)` acquires exclusive program control. Zero clears even tiny digital commands.
Propulsion owns fuel consumption, startup, obstruction and force application. Dry engines remain
observable, with zero usable nominal thrust; the Guest program decides how to handle depletion.
`release()`, `close()`, cancellation, disconnect, replacement and unload release the lease and restore native
redstone. Native redstone may therefore power an engine after program control ends. Program leases
are not serialized into ship/chunk payloads; compatible VM hibernation checkpoints restore them
through the normal peripheral identity checks. Existing Creative operation IDs remain unchanged.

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
Build this version with [SDK 10.0](../README.md#select-the-sdk). Recompile older batch programs.
The generated host validates declared parameter constraints and derives command eligibility.
See the [SDK authoring guide](https://certifiedbadideas.github.io/Compukters-Website/docs/nightly/ADDON-DEVELOPMENT/).
