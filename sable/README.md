# Compukters: Sable

[Downloads, dependencies and Kotlin example](https://certifiedbadideas.github.io/Compukters-Website/addons/sable/)

Construction pose, velocity and mass properties observation and peripheral networks on Sable constructions for Minecraft 1.21.1.

Installation, upstream versions, Guest Kotlin examples, device lifetime and development commands are maintained in the
[canonical Wiki guide](https://certifiedbadideas.github.io/Compukters/SABLE/).

See [addon versioning](https://certifiedbadideas.github.io/Compukters/ADDON-DEVELOPMENT/#first-party-addon-versions)
for the independent `x.y` API/update version and Compukters target line in production JAR names. For combined
Create/Sable/Propulsion and Aeronautics development, use the
[all-addon stand](https://certifiedbadideas.github.io/Compukters/DEV-STAND/).
## Build dependencies

Run `./gradlew :sable:build` from the [repository root](../README.md). Use `-Paddon=sable` to configure just this addon.

The Guest physics API uses value snapshots and the shared stdlib math types: `Vector3d` for vectors,
`Rotation3d` for validated orientation and row-major `Matrix3d` for inertia. Read raw quaternion components
through `snapshot.orientation.quaternion`; use tensor components `m00` through `m22` or matrix/vector operations.
This replaces the earlier PhysicsVector, PhysicsRotation and PhysicsInertiaTensor API.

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
