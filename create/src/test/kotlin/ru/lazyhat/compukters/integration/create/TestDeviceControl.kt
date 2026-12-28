// Copyright 2026 Vsevolod Petrov (lazyhat). Licensed under Apache-2.0.
package ru.lazyhat.compukters.integration.create

import ru.lazyhat.compukters.api.addon.AddonCallResult
import ru.lazyhat.compukters.api.addon.AddonDeviceControl
import ru.lazyhat.compukters.api.addon.addonCompleted
import ru.lazyhat.compukters.api.addon.addonFailed
import ru.lazyhat.compukters.lang.runtime.vm.HostFailureKind

internal class TestDeviceControl : AddonDeviceControl {
    var busy = false
    val owners = mutableSetOf<Pair<String, Int>>()

    override fun <T> controlled(
        contract: String,
        handle: Int,
        invoke: () -> AddonCallResult<T>,
    ): AddonCallResult<T> {
        if (busy) return addonFailed(HostFailureKind.UNAVAILABLE, "Busy")
        owners.add(contract to handle)
        return invoke()
    }

    override fun releaseControl(
        contract: String,
        handle: Int,
    ): AddonCallResult<Unit> {
        owners.remove(contract to handle)
        return addonCompleted(Unit)
    }
}
