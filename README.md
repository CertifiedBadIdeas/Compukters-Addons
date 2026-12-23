# Compukters: Orbitalis

Minecraft 1.21.1 / NeoForge addon connecting Compukters Guest programs to Orbitalis celestial
observations, bounded engines-off forecasts and native ship-transfer lifecycle APIs.
The Guest program owns guidance and engine commands; this addon provides no autopilot.

The mod ID is `compukters_orbitalis`; the Orbitalis Guest API version is 1.3.
Required mods: Compukters, Orbitalis and Sable 2.0.7. Propulsion is needed only by Guest programs
that use its separate thruster API. This repository does not depend on a consumer or development stand.

## Standalone build

Run Gradle on JDK 25 with a Java 21 toolchain. Supply a named Orbitalis development JAR
from the 0.2.0 development line, including ship transfer and approach APIs.

```sh
./gradlew build -PorbitalisDevJar=/path/to/orbitalis-development-mod.jar
```

This downloads the Compukters 0.7.0 SDK and verifies its SHA-256. To use an unpacked SDK
such as 9.0, add `-PcompuktersSdkDirectory=/path/to/sdk` pointing to the directory with
`sdk.properties`. To build the upstream dependency from source, replace the JAR option
with `-PorbitalisCheckout=/path/to/Orbitalis`.

## Source development

The normal checkout is `Compukters/addons/orbitalis`, with an Orbitalis source checkout beside Compukters:

```text
workspace/
├── Orbitalis/
└── Compukters/
    └── addons/orbitalis/
```

Run Gradle with JDK 25 and install a Java 21 toolchain. Prepare the SDK in the selected Compukters
checkout first, then import this repository into the IDE or build it without additional properties:

```sh
../../gradlew stageAddonDevelopmentDependencies
./gradlew check developmentModJar
```

The nested build detects the Compukters checkout. The default upstream path is
`orbitalisCheckout=../../../Orbitalis`. Override these paths for another layout:

```sh
./gradlew check -PcompuktersWorkspace=/path/to/Compukters -PorbitalisCheckout=/path/to/Orbitalis
```

The build compiles against those local sources and the prepared local SDK. It does not launch
Minecraft as part of `check`. The stable development archive is
`build/devlibs/compukters-orbitalis-development-mod.jar`; independent client compositions may consume it.

This repository preserves the original addon's extracted history from Orbitalis-Compukters-Dev.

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
