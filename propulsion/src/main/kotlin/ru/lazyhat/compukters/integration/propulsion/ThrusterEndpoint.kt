// Copyright 2026 Vsevolod Petrov (lazyhat). Licensed under Apache-2.0.
package ru.lazyhat.compukters.integration.propulsion

import ru.lazyhat.compukters.api.addon.minecraft.CompuktersLeasedPeripheralEndpoint
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPersistentPeripheralEndpoint

/** The SDK arbitrates programs. The local lease also excludes ComputerCraft and tracks saved commands. */
internal abstract class ThrusterEndpoint :
    CompuktersPersistentPeripheralEndpoint,
    CompuktersLeasedPeripheralEndpoint {
    private var detach: (() -> Unit)? = null

    override fun acquire() = Unit

    fun <T : Any> claim(
        leases: ThrusterControlLeases<T>,
        entity: T,
        owner: Any,
        valid: () -> Boolean,
        cleanup: () -> Unit,
    ): Boolean {
        if (!leases.claim(entity, owner, valid, cleanup)) return false
        if (detach == null) detach = { leases.release(entity, owner) }
        return true
    }

    override fun release() {
        val action = detach
        detach = null
        action?.invoke()
    }
}
