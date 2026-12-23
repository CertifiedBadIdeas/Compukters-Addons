# Compukters: Orbitalis

[Downloads, dependencies and Kotlin example](https://certifiedbadideas.github.io/Compukters-Website/addons/orbitalis/)

Minecraft 1.21.1 / NeoForge addon connecting Compukters Guest programs to Orbitalis celestial
observations, bounded engines-off forecasts and native ship-transfer lifecycle APIs.
The Guest program owns guidance and engine commands; this addon provides no autopilot.

The mod ID is `compukters_orbitalis`; the Orbitalis Guest API version is 1.3.
Required mods: Compukters, Orbitalis and Sable 2.0.7. Propulsion is needed only by Guest programs
that use its separate thruster API. This repository does not depend on a consumer or development stand.

## Build

From the [repository root](../README.md), supply a named Orbitalis development JAR
from the 0.2.0 line with ship transfer and approach APIs.

```sh
./gradlew :orbitalis:build -PorbitalisDevJar=/path/to/orbitalis-development-mod.jar
```

Alternatively use `-PorbitalisCheckout=/path/to/Orbitalis`. The `:orbitalis:developmentModJar`
task produces `orbitalis/build/devlibs/compukters-orbitalis-development-mod.jar`.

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

`Navigation.approach()` observes the target explicitly designated on the Orbitalis map for this ship.
Live instruments use same-chart hull centres and velocities. A sleeping or other-chart target
returns `OUT_OF_RANGE` without loading it.
