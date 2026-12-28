/*
 * The Compukters Developers
 *
 * Copyright 2026 Vsevolod Petrov (lazyhat)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package ru.lazyhat.compukters.integration.create

import com.simibubi.create.content.fluids.pump.PumpBlockEntity
import com.simibubi.create.content.fluids.tank.BoilerData
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity
import com.simibubi.create.content.kinetics.gauge.SpeedGaugeBlockEntity
import com.simibubi.create.content.kinetics.gauge.StressGaugeBlockEntity
import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity
import com.simibubi.create.content.logistics.BigItemStack
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour.RequestType
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager
import com.simibubi.create.content.logistics.stockTicker.PackageOrder
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity
import com.simibubi.create.content.trains.station.StationBlockEntity
import create.CreateAddonContract
import create.CreateCapabilityHandler
import create.FluidTankState
import create.TrainStationState
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.phys.AABB
import net.neoforged.neoforge.capabilities.Capabilities
import ru.lazyhat.compukters.api.addon.AddonCallResult
import ru.lazyhat.compukters.api.addon.addonCompleted
import ru.lazyhat.compukters.api.addon.addonFailed
import ru.lazyhat.compukters.api.addon.addonPending
import ru.lazyhat.compukters.api.addon.addonPollCompleted
import ru.lazyhat.compukters.api.addon.addonPollFailed
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersAddonHostFactory
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersAddonRegistry
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersComputerContext
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersLeasedPeripheralEndpoint
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralAccessException
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralContact
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralContract
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralDevice
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralEndpoint
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralGeometryProvider
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralLookupStatus
import ru.lazyhat.compukters.integration.create.actuators.ProgrammableClutchBlockEntity
import ru.lazyhat.compukters.integration.create.actuators.ProgrammablePumpBlock
import ru.lazyhat.compukters.lang.runtime.vm.HostFailureKind

object CreatePeripheralIntegration {
    private val contracts =
        PeripheralKind.entries.associateWith { kind ->
            CompuktersPeripheralContract("create:${kind.deviceKey}", kind.deviceKey, kind.guestLookupType) { location ->
                resolveEndpoint(location.level, location.position, kind) { location.isReachable() }
            }
        }

    fun register() {
        CompuktersAddonRegistry.registerShared(
            CreateAddonContract.guestApi(CreatePeripheralIntegration::class.java),
            CompuktersAddonHostFactory { computer ->
                CreateAddonContract.host(
                    CreateHostState(
                        computer = computer,
                        resolveSide = { side, kind -> resolveEndpoint(computer, side, kind) },
                        resolveName = { name, kind -> resolveNamedEndpoint(computer, name, kind) },
                        acquireSide = { side, kind -> computer.peripheralAt(contracts.getValue(kind), side) },
                        acquireName = { name, kind -> computer.peripheralNamed(contracts.getValue(kind), name) },
                        resolveHandle = { handle, kind -> computer.peripheral(contracts.getValue(kind), handle) },
                    ),
                    computer,
                )
            },
            object : CompuktersPeripheralGeometryProvider {
                override fun resolve(contact: CompuktersPeripheralContact) = resolvePeripheral(contact)

                override fun bounds(contact: CompuktersPeripheralContact): AABB? {
                    val tank = contact.level.getBlockEntity(contact.position) as? FluidTankBlockEntity ?: return null
                    val controller = fluidTankController(contact.level, tank) ?: return null
                    return AABB(controller.blockPos).expandTowards(
                        (controller.width - 1).toDouble(),
                        (controller.height - 1).toDouble(),
                        (controller.width - 1).toDouble(),
                    )
                }
            },
            contracts.values.toList(),
        )
    }

    private fun resolvePeripheral(contact: CompuktersPeripheralContact): CompuktersPeripheralDevice? =
        when (val entity = contact.level.getBlockEntity(contact.position)) {
            is ProgrammableClutchBlockEntity -> {
                CompuktersPeripheralDevice(contact.position, PeripheralKind.CLUTCH.deviceKey)
            }

            is PumpBlockEntity -> {
                if (entity.blockState.block is ProgrammablePumpBlock) {
                    CompuktersPeripheralDevice(contact.position, PeripheralKind.PUMP.deviceKey)
                } else {
                    null
                }
            }

            is SpeedGaugeBlockEntity -> {
                CompuktersPeripheralDevice(contact.position, PeripheralKind.SPEEDOMETER.deviceKey)
            }

            is StressGaugeBlockEntity -> {
                CompuktersPeripheralDevice(contact.position, PeripheralKind.STRESSOMETER.deviceKey)
            }

            is SpeedControllerBlockEntity -> {
                CompuktersPeripheralDevice(contact.position, PeripheralKind.ROTATION_CONTROLLER.deviceKey)
            }

            is StationBlockEntity -> {
                CompuktersPeripheralDevice(contact.position, PeripheralKind.TRAIN_STATION.deviceKey)
            }

            is StockTickerBlockEntity -> {
                CompuktersPeripheralDevice(contact.position, PeripheralKind.STOCK_TICKER.deviceKey)
            }

            is FluidTankBlockEntity -> {
                fluidTankController(contact.level, entity)?.let { controller ->
                    val kind = if (controller.boiler.isActive) PeripheralKind.BOILER else PeripheralKind.FLUID_TANK
                    CompuktersPeripheralDevice(controller.blockPos.immutable(), kind.deviceKey)
                }
            }

            else -> {
                null
            }
        }

    private fun resolveEndpoint(
        computer: CompuktersComputerContext,
        side: Int,
        kind: PeripheralKind,
    ): CreateDeviceEndpoint? {
        val level = computer.level
        check(level.server.isSameThread) { "Create peripherals must be accessed on the server thread" }
        val direction = computer.adjacentDirection(side) ?: return null
        val position = computer.position.relative(direction)
        return resolveEndpoint(computer.level, position, kind)
    }

    private fun resolveNamedEndpoint(
        computer: CompuktersComputerContext,
        name: String,
        kind: PeripheralKind,
    ): CreateNamedResolution {
        val lookup = computer.findPeripheral(name)
        return when (lookup.status) {
            CompuktersPeripheralLookupStatus.FOUND -> {
                val device = checkNotNull(lookup.device)
                if (device.deviceKey != kind.deviceKey) {
                    CreateNamedResolution.Failed(
                        HostFailureKind.UNAVAILABLE,
                        "Named peripheral is not the requested Create device type",
                    )
                } else {
                    resolveEndpoint(
                        computer.level,
                        device.anchor,
                        kind,
                        latchingValidity { computer.isPeripheralReachable(device) },
                    )?.let(CreateNamedResolution::Found)
                        ?: CreateNamedResolution.Failed(
                            HostFailureKind.UNAVAILABLE,
                            "Named Create device was removed, replaced, or unloaded",
                        )
                }
            }

            CompuktersPeripheralLookupStatus.MISSING -> {
                CreateNamedResolution.Failed(HostFailureKind.UNAVAILABLE, "No reachable Create peripheral has that name")
            }

            CompuktersPeripheralLookupStatus.AMBIGUOUS -> {
                CreateNamedResolution.Failed(HostFailureKind.OTHER, "More than one reachable Create peripheral has that name")
            }

            CompuktersPeripheralLookupStatus.INVALID_NAME -> {
                CreateNamedResolution.Failed(HostFailureKind.OTHER, "Invalid peripheral name")
            }

            CompuktersPeripheralLookupStatus.TOPOLOGY_LIMIT_EXCEEDED -> {
                CreateNamedResolution.Failed(HostFailureKind.UNAVAILABLE, "Peripheral discovery limit exceeded")
            }
        }
    }

    private fun resolveEndpoint(
        level: ServerLevel,
        position: BlockPos,
        kind: PeripheralKind,
        reachable: () -> Boolean = { true },
    ): CreateDeviceEndpoint? {
        if (!level.hasChunkAt(position)) return null
        return when (val entity = level.getBlockEntity(position)) {
            is ProgrammableClutchBlockEntity -> {
                if (kind ==
                    PeripheralKind.CLUTCH
                ) {
                    ClutchEndpoint(level, position, entity, reachable)
                } else {
                    null
                }
            }

            is PumpBlockEntity -> {
                if (kind == PeripheralKind.PUMP && entity.blockState.block is ProgrammablePumpBlock) {
                    PumpEndpoint(level, position, entity, reachable)
                } else {
                    null
                }
            }

            is SpeedGaugeBlockEntity -> {
                if (kind == PeripheralKind.SPEEDOMETER) {
                    SpeedometerEndpoint(level, position, entity, reachable)
                } else {
                    null
                }
            }

            is StressGaugeBlockEntity -> {
                if (kind == PeripheralKind.STRESSOMETER) {
                    StressometerEndpoint(level, position, entity, reachable)
                } else {
                    null
                }
            }

            is SpeedControllerBlockEntity -> {
                if (kind == PeripheralKind.ROTATION_CONTROLLER) {
                    RotationControllerEndpoint(level, position, entity, reachable)
                } else {
                    null
                }
            }

            is StationBlockEntity -> {
                if (kind == PeripheralKind.TRAIN_STATION) TrainStationEndpoint(level, position, entity, reachable) else null
            }

            is StockTickerBlockEntity -> {
                if (kind == PeripheralKind.STOCK_TICKER) {
                    StockTickerEndpoint(level, position, entity, reachable)
                } else {
                    null
                }
            }

            is FluidTankBlockEntity -> {
                when (kind) {
                    PeripheralKind.BOILER -> {
                        boilerController(level, entity)?.let { controller ->
                            BoilerEndpoint(level, position, entity, controller, reachable)
                        }
                    }

                    PeripheralKind.FLUID_TANK -> {
                        fluidTankController(level, entity)?.takeUnless { it.boiler.isActive }?.let { controller ->
                            FluidTankEndpoint(level, controller.blockPos.immutable(), controller, reachable)
                        }
                    }

                    else -> {
                        null
                    }
                }
            }

            else -> {
                null
            }
        }
    }
}

internal class CreateHostState(
    private val resolveSide: (Int, PeripheralKind) -> CreateDeviceEndpoint?,
    private val resolveName: (String, PeripheralKind) -> CreateNamedResolution,
    private val acquireSide: ((Int, PeripheralKind) -> Int)? = null,
    private val acquireName: ((String, PeripheralKind) -> Int)? = null,
    private val resolveHandle: ((Int, PeripheralKind) -> CreateDeviceEndpoint)? = null,
    private val computer: CompuktersComputerContext? = null,
) : CreateCapabilityHandler {
    constructor(resolveSide: (Int, PeripheralKind) -> CreateDeviceEndpoint?) : this(
        resolveSide,
        { _, _ -> CreateNamedResolution.Failed(HostFailureKind.UNAVAILABLE, "No reachable Create peripheral has that name") },
    )

    private val handles = linkedMapOf<Int, CreateDeviceEndpoint>()
    private val handlesByEndpoint = mutableMapOf<Any, Int>()
    private val snapshots = linkedMapOf<Int, RetainedStockSnapshot>()
    private var accessFailure: CompuktersPeripheralAccessException? = null
    private var nextHandle = 1
    private var nextSnapshotHandle = 1
    private var resourcesUsed = false

    override fun displayLinkSetText(argument0: String): AddonCallResult<Unit> =
        ComputerTextSource.publish(checkNotNull(computer), argument0)

    // Host-state test helpers; Guest acquisition is owned by the generated typed provider.
    internal fun acquireSpeedometer(argument0: Int): AddonCallResult<Int> = acquire(argument0, PeripheralKind.SPEEDOMETER)

    override fun speed(argument0: Int): AddonCallResult<Float> = withEndpoint<SpeedometerAccess, Float>(argument0) { it.speed() }

    override fun awaitSpeedChange(argument0: Int): AddonCallResult<Float> {
        val endpoint = endpoint<SpeedometerAccess>(argument0) ?: return endpointFailure()
        if (!endpoint.valid()) return staleEndpoint(endpoint)
        val speedBits = endpoint.speed().toBits()
        return addonPending {
            if (endpoint<SpeedometerAccess>(argument0) !== endpoint || !endpoint.valid()) {
                removeEndpoint(endpoint)
                addonPollFailed(HostFailureKind.INPUT_OUTPUT, STALE_PERIPHERAL_DETAIL)
            } else {
                endpoint.speed().takeIf { it.toBits() != speedBits }?.let(::addonPollCompleted)
            }
        }
    }

    internal fun acquireStressometer(argument0: Int): AddonCallResult<Int> = acquire(argument0, PeripheralKind.STRESSOMETER)

    override fun stress(argument0: Int): AddonCallResult<Float> = withEndpoint<StressometerAccess, Float>(argument0) { it.stress() }

    override fun capacity(argument0: Int): AddonCallResult<Float> = withEndpoint<StressometerAccess, Float>(argument0) { it.capacity() }

    override fun awaitStressChange(argument0: Int): AddonCallResult<Unit> {
        val endpoint = endpoint<StressometerAccess>(argument0) ?: return endpointFailure()
        if (!endpoint.valid()) return staleEndpoint(endpoint)
        val stressBits = endpoint.stress().toBits()
        val capacityBits = endpoint.capacity().toBits()
        return addonPending {
            if (endpoint<StressometerAccess>(argument0) !== endpoint || !endpoint.valid()) {
                removeEndpoint(endpoint)
                addonPollFailed(HostFailureKind.INPUT_OUTPUT, STALE_PERIPHERAL_DETAIL)
            } else if (endpoint.stress().toBits() != stressBits || endpoint.capacity().toBits() != capacityBits) {
                addonPollCompleted(Unit)
            } else {
                null
            }
        }
    }

    internal fun acquireRotationController(argument0: Int): AddonCallResult<Int> = acquire(argument0, PeripheralKind.ROTATION_CONTROLLER)

    override fun targetSpeed(argument0: Int): AddonCallResult<Int> =
        withEndpoint<RotationControllerAccess, Int>(argument0) { it.targetSpeed() }

    override fun setTargetSpeed(
        argument0: Int,
        argument1: Int,
    ): AddonCallResult<Int> = withEndpoint<RotationControllerAccess, Int>(argument0) { it.setTargetSpeed(argument1) }

    internal fun acquireRotationControllerByName(argument0: String): AddonCallResult<Int> =
        acquireNamed(argument0, PeripheralKind.ROTATION_CONTROLLER)

    internal fun acquireSpeedometerByName(argument0: String): AddonCallResult<Int> = acquireNamed(argument0, PeripheralKind.SPEEDOMETER)

    internal fun acquireStressometerByName(argument0: String): AddonCallResult<Int> = acquireNamed(argument0, PeripheralKind.STRESSOMETER)

    internal fun acquireStockTicker(argument0: Int): AddonCallResult<Int> = acquire(argument0, PeripheralKind.STOCK_TICKER)

    internal fun acquireStockTickerByName(argument0: String): AddonCallResult<Int> = acquireNamed(argument0, PeripheralKind.STOCK_TICKER)

    internal fun acquire(argument0: Int): AddonCallResult<Int> = acquire(argument0, PeripheralKind.BOILER)

    internal fun acquireByName(argument0: String): AddonCallResult<Int> = acquireNamed(argument0, PeripheralKind.BOILER)

    override fun waterSupply(argument0: Int): AddonCallResult<Float> = withEndpoint<BoilerAccess, Float>(argument0) { it.waterSupply() }

    override fun waterLevel(argument0: Int): AddonCallResult<Int> = withEndpoint<BoilerAccess, Int>(argument0) { it.waterLevel() }

    override fun heatLevel(argument0: Int): AddonCallResult<Int> = withEndpoint<BoilerAccess, Int>(argument0) { it.heatLevel() }

    override fun level(argument0: Int): AddonCallResult<Int> = withEndpoint<BoilerAccess, Int>(argument0) { it.level() }

    override fun isPassive(argument0: Int): AddonCallResult<Boolean> = withEndpoint<BoilerAccess, Boolean>(argument0) { it.isPassive() }

    internal fun fluidTankAcquire(argument0: Int): AddonCallResult<Int> = acquire(argument0, PeripheralKind.FLUID_TANK)

    internal fun fluidTankAcquireByName(argument0: String): AddonCallResult<Int> = acquireNamed(argument0, PeripheralKind.FLUID_TANK)

    override fun fluidTankState(argument0: Int): AddonCallResult<FluidTankState> =
        withEndpoint<FluidTankAccess, FluidTankState>(argument0) { it.state() }

    override fun trainStationState(argument0: Int): AddonCallResult<TrainStationState> =
        withEndpoint<TrainStationEndpoint, TrainStationState>(argument0) { it.state() }

    override fun snapshot(argument0: Int): AddonCallResult<Int> {
        val endpoint = endpoint<StockTickerAccess>(argument0) ?: return endpointFailure()
        if (!endpoint.valid()) return staleEndpoint(endpoint)
        if (snapshots.size >= MAXIMUM_STOCK_SNAPSHOTS) {
            return addonFailed(HostFailureKind.UNAVAILABLE, "Create stock snapshot limit was reached")
        }
        val entries =
            endpoint.snapshot(MAXIMUM_STOCK_ENTRIES)
                ?: return addonFailed(HostFailureKind.UNAVAILABLE, "Create stock exceeds the snapshot entry limit")
        val handle = nextSnapshotHandle++
        snapshots[handle] = RetainedStockSnapshot(endpoint, entries)
        return addonCompleted(handle)
    }

    override fun snapshotSize(argument0: Int): AddonCallResult<Int> = withSnapshot(argument0) { addonCompleted(it.entries.size) }

    override fun snapshotItemId(
        argument0: Int,
        argument1: Int,
    ): AddonCallResult<String> = withStockEntry(argument0, argument1) { addonCompleted(it.itemId) }

    override fun snapshotDisplayName(
        argument0: Int,
        argument1: Int,
    ): AddonCallResult<String> = withStockEntry(argument0, argument1) { addonCompleted(it.displayName) }

    override fun snapshotCount(
        argument0: Int,
        argument1: Int,
    ): AddonCallResult<Int> = withStockEntry(argument0, argument1) { addonCompleted(it.count) }

    override fun findItem(
        argument0: Int,
        argument1: String,
        argument2: Int,
    ): AddonCallResult<Int> =
        withSnapshot(argument0) { snapshot ->
            when {
                !validItemId(argument1) -> addonFailed(HostFailureKind.OTHER, "Create item ID is invalid")
                argument2 < 0 -> addonFailed(HostFailureKind.OTHER, "Create stock search start index is negative")
                else -> addonCompleted(snapshot.entries.indexOfFirstFrom(argument2) { it.itemId == argument1 })
            }
        }

    override fun closeSnapshot(argument0: Int): AddonCallResult<Unit> {
        snapshots.remove(argument0)
        return addonCompleted(Unit)
    }

    override fun request(
        argument0: Int,
        argument1: Int,
        argument2: Int,
        argument3: String,
    ): AddonCallResult<Boolean> =
        withStockEntry(argument0, argument1) { entry ->
            when {
                argument2 !in 1..MAXIMUM_REQUEST_QUANTITY -> {
                    addonFailed(HostFailureKind.OTHER, "Create stock request quantity must be 1..$MAXIMUM_REQUEST_QUANTITY")
                }

                argument2 > entry.count -> {
                    addonFailed(HostFailureKind.UNAVAILABLE, "Requested quantity exceeds the stock snapshot")
                }

                !validPackageAddress(argument3) -> {
                    addonFailed(HostFailureKind.OTHER, "Create package address is invalid")
                }

                else -> {
                    entry.request(argument2, argument3)?.let(::addonCompleted)
                        ?: addonFailed(HostFailureKind.UNAVAILABLE, "Requested Create stock is no longer available")
                }
            }
        }

    override fun pumpReversed(argument0: Int): AddonCallResult<Boolean> = withEndpoint<PumpAccess, Boolean>(argument0) { it.reversed() }

    override fun setPumpReversed(
        argument0: Int,
        argument1: Boolean,
    ): AddonCallResult<Boolean> =
        withEndpoint<PumpAccess, Boolean>(argument0) {
            it.setReversed(argument1)
        }

    override fun clutchConnected(argument0: Int): AddonCallResult<Boolean> =
        withEndpoint<ClutchAccess, Boolean>(argument0) { it.connected() }

    override fun setClutchConnected(
        argument0: Int,
        argument1: Boolean,
    ): AddonCallResult<Boolean> =
        withEndpoint<ClutchAccess, Boolean>(argument0) {
            it.setConnected(argument1)
        }

    override fun checkpoint(): ByteArray {
        check(!resourcesUsed && handles.isEmpty() && snapshots.isEmpty()) { "Active Create resources do not support hibernation" }
        return byteArrayOf()
    }

    override fun restoreCheckpoint(state: ByteArray) {
        require(state.isEmpty()) { "Create resources do not support restoration" }
        reset()
    }

    override fun reset() {
        resourcesUsed = false
        handles.clear()
        handlesByEndpoint.clear()
        snapshots.clear()
        nextHandle = 1
        nextSnapshotHandle = 1
    }

    private fun acquire(
        side: Int,
        kind: PeripheralKind,
    ): AddonCallResult<Int> {
        acquireSide?.let { acquire -> return acquireShared { acquire(side, kind) } }
        if (side !in 0..5) return addonFailed(HostFailureKind.OTHER, "Invalid Create kinetic side")
        val endpoint =
            resolveSide(side, kind)
                ?: return addonFailed(
                    HostFailureKind.UNAVAILABLE,
                    when (kind) {
                        PeripheralKind.STOCK_TICKER -> "No Create Stock Ticker is attached on that side"
                        PeripheralKind.BOILER -> "No active Create boiler is attached on that side"
                        else -> "No matching Create kinetic device is attached on that side"
                    },
                )
        return retain(endpoint)
    }

    private fun acquireNamed(
        name: String,
        kind: PeripheralKind,
    ): AddonCallResult<Int> {
        acquireName?.let { acquire -> return acquireShared { acquire(name, kind) } }
        return when (val resolution = resolveName(name, kind)) {
            is CreateNamedResolution.Failed -> addonFailed(resolution.kind, resolution.detail)
            is CreateNamedResolution.Found -> retain(resolution.endpoint)
        }
    }

    private inline fun acquireShared(acquire: () -> Int): AddonCallResult<Int> =
        try {
            val handle = acquire()
            if (handle == 0) {
                endpointFailure()
            } else {
                resourcesUsed = true
                addonCompleted(handle)
            }
        } catch (failure: CompuktersPeripheralAccessException) {
            addonFailed(failure.kind, failure.message)
        }

    private fun retain(endpoint: CreateDeviceEndpoint): AddonCallResult<Int> {
        val existing = handlesByEndpoint[endpoint.identity]
        if (existing != null) {
            val retained = handles[existing]
            if (retained != null && retained.valid()) return addonCompleted(existing)
            if (retained != null) removeEndpoint(retained) else handlesByEndpoint.remove(endpoint.identity)
        }
        if (handles.size >= MAXIMUM_HANDLES) {
            return addonFailed(HostFailureKind.UNAVAILABLE, "Create kinetic device handle limit was reached")
        }
        val handle = nextHandle++
        handles[handle] = endpoint
        handlesByEndpoint[endpoint.identity] = handle
        return addonCompleted(handle)
    }

    private inline fun <reified T : CreateDeviceEndpoint, R> withEndpoint(
        handle: Int,
        operation: (T) -> R,
    ): AddonCallResult<R> {
        val endpoint = endpoint<T>(handle) ?: return endpointFailure()
        return if (endpoint.valid()) addonCompleted(operation(endpoint)) else staleEndpoint(endpoint)
    }

    private inline fun <reified T : CreateDeviceEndpoint> endpoint(handle: Int): T? {
        accessFailure = null
        resourcesUsed = true
        val resolve = resolveHandle ?: return handles[handle] as? T
        val kind =
            when (T::class) {
                SpeedometerAccess::class -> PeripheralKind.SPEEDOMETER
                StressometerAccess::class -> PeripheralKind.STRESSOMETER
                RotationControllerAccess::class -> PeripheralKind.ROTATION_CONTROLLER
                TrainStationEndpoint::class -> PeripheralKind.TRAIN_STATION
                StockTickerAccess::class -> PeripheralKind.STOCK_TICKER
                BoilerAccess::class -> PeripheralKind.BOILER
                FluidTankAccess::class -> PeripheralKind.FLUID_TANK
                PumpAccess::class -> PeripheralKind.PUMP
                ClutchAccess::class -> PeripheralKind.CLUTCH
                else -> error("Unknown Create endpoint contract")
            }
        return try {
            resolve(handle, kind) as? T
        } catch (failure: CompuktersPeripheralAccessException) {
            accessFailure = failure
            null
        }
    }

    private inline fun <R> withSnapshot(
        handle: Int,
        operation: (RetainedStockSnapshot) -> AddonCallResult<R>,
    ): AddonCallResult<R> {
        val snapshot = snapshots[handle] ?: return addonFailed(HostFailureKind.UNAVAILABLE, "Create stock snapshot is unavailable")
        if (!snapshot.endpoint.valid()) return staleEndpoint(snapshot.endpoint)
        return operation(snapshot)
    }

    private inline fun <R> withStockEntry(
        handle: Int,
        index: Int,
        operation: (StockSnapshotEntry) -> AddonCallResult<R>,
    ): AddonCallResult<R> =
        withSnapshot(handle) { snapshot ->
            val entry =
                snapshot.entries.getOrNull(index)
                    ?: return@withSnapshot addonFailed(HostFailureKind.OTHER, "Create stock snapshot index is out of range")
            operation(entry)
        }

    private fun endpointFailure(): AddonCallResult<Nothing> {
        val failure = accessFailure
        accessFailure = null
        return if (failure == null) {
            addonFailed(HostFailureKind.UNAVAILABLE, "Create kinetic device handle is unavailable")
        } else {
            addonFailed(failure.kind, failure.message)
        }
    }

    private fun staleEndpoint(endpoint: CreateDeviceEndpoint): AddonCallResult<Nothing> {
        removeEndpoint(endpoint)
        return addonFailed(
            HostFailureKind.INPUT_OUTPUT,
            when (endpoint) {
                is TrainStationEndpoint -> "Create train station was removed, disconnected, or unloaded"
                is StockTickerAccess -> STALE_STOCK_TICKER_DETAIL
                is BoilerAccess -> STALE_BOILER_DETAIL
                is FluidTankAccess -> "Create fluid tank was removed, reconfigured, disconnected, or unloaded"
                else -> STALE_PERIPHERAL_DETAIL
            },
        )
    }

    private fun removeEndpoint(endpoint: CreateDeviceEndpoint) {
        val handle = handlesByEndpoint.remove(endpoint.identity) ?: return
        handles.remove(handle)
        snapshots.entries.removeIf { it.value.endpoint.identity === endpoint.identity }
    }
}

internal data class RetainedStockSnapshot(
    val endpoint: StockTickerAccess,
    val entries: List<StockSnapshotEntry>,
)

internal interface StockSnapshotEntry {
    val itemId: String
    val displayName: String
    val count: Int

    /** Null means the exact variant no longer has enough current stock. */
    fun request(
        quantity: Int,
        address: String,
    ): Boolean?
}

internal interface StockTickerAccess : CreateDeviceEndpoint {
    /** Null means more entries than [maximumEntries], with no partial result. */
    fun snapshot(maximumEntries: Int): List<StockSnapshotEntry>?
}

private fun validPackageAddress(address: String): Boolean =
    address.isNotBlank() && address.toByteArray(Charsets.UTF_8).size <= MAXIMUM_ADDRESS_BYTES && address.none(Char::isISOControl)

private fun validItemId(itemId: String): Boolean =
    itemId.isNotBlank() && itemId.toByteArray(Charsets.UTF_8).size <= MAXIMUM_ITEM_ID_BYTES && itemId.none(Char::isISOControl)

private inline fun <T> List<T>.indexOfFirstFrom(
    fromIndex: Int,
    predicate: (T) -> Boolean,
): Int {
    for (index in fromIndex until size) {
        if (predicate(this[index])) return index
    }
    return -1
}

internal enum class PeripheralKind {
    SPEEDOMETER,
    STRESSOMETER,
    ROTATION_CONTROLLER,
    STOCK_TICKER,
    BOILER,
    FLUID_TANK,
    PUMP,
    CLUTCH,
    TRAIN_STATION,
    ;

    val deviceKey: String
        get() = name.lowercase()

    val guestLookupType: String
        get() =
            when (this) {
                SPEEDOMETER -> "create.kinetics.Speedometer"
                STRESSOMETER -> "create.kinetics.Stressometer"
                ROTATION_CONTROLLER -> "create.kinetics.RotationController"
                STOCK_TICKER -> "create.logistics.StockTicker"
                BOILER -> "create.boiler.Boiler"
                FLUID_TANK -> "create.fluids.FluidTank"
                PUMP -> "create.actuators.Pump"
                CLUTCH -> "create.actuators.Clutch"
                TRAIN_STATION -> "create.trains.TrainStation"
            }
}

internal sealed interface CreateNamedResolution {
    data class Found(
        val endpoint: CreateDeviceEndpoint,
    ) : CreateNamedResolution

    data class Failed(
        val kind: HostFailureKind,
        val detail: String,
    ) : CreateNamedResolution
}

internal interface CreateDeviceEndpoint : CompuktersPeripheralEndpoint

internal interface SpeedometerAccess : CreateDeviceEndpoint {
    fun speed(): Float
}

internal interface StressometerAccess : CreateDeviceEndpoint {
    fun stress(): Float

    fun capacity(): Float
}

internal interface RotationControllerAccess : CreateDeviceEndpoint {
    fun targetSpeed(): Int

    fun setTargetSpeed(speed: Int): Int
}

internal interface FluidTankAccess : CreateDeviceEndpoint {
    fun state(): FluidTankState
}

internal interface BoilerAccess : CreateDeviceEndpoint {
    fun waterSupply(): Float

    fun waterLevel(): Int

    fun heatLevel(): Int

    fun level(): Int

    fun isPassive(): Boolean
}

private abstract class BoundCreateEndpoint<T : BlockEntity>(
    protected val level: ServerLevel,
    private val position: BlockPos,
    protected val entity: T,
    private val reachable: () -> Boolean,
) : CreateDeviceEndpoint {
    override val identity: Any
        get() = entity

    override fun valid(): Boolean {
        check(level.server.isSameThread) { "Create peripherals must be accessed on the server thread" }
        return reachable() && !entity.isRemoved && level.hasChunkAt(position) && level.getBlockEntity(position) === entity
    }
}

private class SpeedometerEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: SpeedGaugeBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<SpeedGaugeBlockEntity>(level, position, entity, reachable),
    SpeedometerAccess {
    override fun speed(): Float = entity.getSpeed()
}

private class StressometerEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: StressGaugeBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<StressGaugeBlockEntity>(level, position, entity, reachable),
    StressometerAccess {
    override fun stress(): Float = entity.getNetworkStress()

    override fun capacity(): Float = entity.getNetworkCapacity()
}

private class RotationControllerEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: SpeedControllerBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<SpeedControllerBlockEntity>(level, position, entity, reachable),
    RotationControllerAccess {
    override fun targetSpeed(): Int = entity.targetSpeed.getValue()

    override fun setTargetSpeed(speed: Int): Int {
        entity.targetSpeed.setValue(speed)
        return entity.targetSpeed.getValue()
    }
}

private class TrainStationEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: StationBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<StationBlockEntity>(level, position, entity, reachable) {
    fun state(): TrainStationState {
        val station = entity.station
        val present = station?.presentTrain
        val train = present ?: station?.imminentTrain
        return TrainStationState(
            level.gameTime,
            station != null,
            station?.name.orEmpty(),
            train != null && present == null,
            present != null,
            train?.id?.toString().orEmpty(),
            train?.name?.string.orEmpty(),
        )
    }
}

private class StockTickerEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: StockTickerBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<StockTickerBlockEntity>(level, position, entity, reachable),
    StockTickerAccess {
    override fun snapshot(maximumEntries: Int): List<StockSnapshotEntry>? {
        val stock = entity.getAccurateSummary().stacks
        if (stock.size > maximumEntries) return null
        return stock.map { entry ->
            val stack = entry.stack.copyWithCount(1)
            TickerStockEntry(entity, stack, entry.count)
        }
    }
}

private class FluidTankEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: FluidTankBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<FluidTankBlockEntity>(level, position, entity, reachable),
    FluidTankAccess {
    private val originalSize = entity.totalTankSize
    private val originalWidth = entity.width
    private val originalHeight = entity.height

    override fun valid(): Boolean =
        super.valid() && entity.isController && !entity.boiler.isActive &&
            entity.totalTankSize == originalSize && entity.width == originalWidth && entity.height == originalHeight &&
            level.getCapability(Capabilities.FluidHandler.BLOCK, entity.blockPos, null) != null

    override fun state(): FluidTankState {
        val handler = checkNotNull(level.getCapability(Capabilities.FluidHandler.BLOCK, entity.blockPos, null))
        val fluid = handler.getFluidInTank(0)
        return FluidTankState(
            level.gameTime,
            if (fluid.isEmpty) "" else BuiltInRegistries.FLUID.getKey(fluid.fluid).toString(),
            fluid.amount,
            handler.getTankCapacity(0),
            originalSize,
        )
    }
}

private class BoilerEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: FluidTankBlockEntity,
    private val controller: FluidTankBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<FluidTankBlockEntity>(level, position, entity, reachable),
    BoilerAccess {
    private val originalSize = controller.getTotalTankSize()
    private val originalWidth = controller.getWidth()
    private val originalHeight = controller.getHeight()

    override fun valid(): Boolean =
        super.valid() &&
            level.hasChunkAt(controller.blockPos) &&
            !controller.isRemoved &&
            level.getBlockEntity(controller.blockPos) === controller &&
            entity.getControllerBE() === controller &&
            controller.getTotalTankSize() == originalSize &&
            controller.getWidth() == originalWidth &&
            controller.getHeight() == originalHeight &&
            controller.boiler.isActive

    override fun waterSupply(): Float = controller.boiler.waterSupply

    override fun waterLevel(): Int = controller.boiler.getMaxHeatLevelForWaterSupply()

    override fun heatLevel(): Int = displayHeatLevel(controller.boiler)

    override fun level(): Int = activeBoilerLevel(controller.boiler, originalSize)

    override fun isPassive(): Boolean = passiveBoilerStatus(controller.boiler, originalSize)
}

internal fun activeBoilerLevel(
    boiler: BoilerData,
    tankSize: Int,
): Int =
    minOf(
        boiler.activeHeat,
        boiler.getMaxHeatLevelForWaterSupply(),
        boiler.getMaxHeatLevelForBoilerSize(tankSize),
    )

internal fun displayHeatLevel(boiler: BoilerData): Int = if (boiler.passiveHeat) 1 else boiler.activeHeat

internal fun passiveBoilerStatus(
    boiler: BoilerData,
    tankSize: Int,
): Boolean = boiler.isPassive(tankSize)

private fun boilerController(
    level: ServerLevel,
    tank: FluidTankBlockEntity,
): FluidTankBlockEntity? = fluidTankController(level, tank)?.takeIf { it.boiler.isActive }

private fun fluidTankController(
    level: ServerLevel,
    tank: FluidTankBlockEntity,
): FluidTankBlockEntity? {
    val controllerPosition = tank.getController()
    if (!level.hasChunkAt(controllerPosition)) return null
    val controller = level.getBlockEntity(controllerPosition) as? FluidTankBlockEntity ?: return null
    return controller.takeIf { it.isController && tank.getControllerBE() === it }
}

private class TickerStockEntry(
    private val ticker: StockTickerBlockEntity,
    private val stack: ItemStack,
    override val count: Int,
) : StockSnapshotEntry {
    override val itemId: String = BuiltInRegistries.ITEM.getKey(stack.item).toString()
    override val displayName: String = stack.hoverName.string.take(MAXIMUM_DISPLAY_NAME_LENGTH)

    override fun request(
        quantity: Int,
        address: String,
    ): Boolean? {
        val current = LogisticsManager.getStockOf(ticker.behaviour.freqId, stack, null)
        if (current < quantity) return null
        val order = PackageOrder(listOf(BigItemStack(stack.copy(), quantity)))
        return ticker.broadcastPackageRequest(RequestType.RESTOCK, order, null, address)
    }
}

private const val MAXIMUM_HANDLES = 64
private const val MAXIMUM_STOCK_SNAPSHOTS = 4
private const val MAXIMUM_STOCK_ENTRIES = 256
private const val MAXIMUM_REQUEST_QUANTITY = 4_096
private const val MAXIMUM_ADDRESS_BYTES = 64
private const val MAXIMUM_ITEM_ID_BYTES = 256
private const val MAXIMUM_DISPLAY_NAME_LENGTH = 128
private const val STALE_PERIPHERAL_DETAIL = "Create kinetic device was removed, replaced, disconnected, or unloaded"
private const val STALE_STOCK_TICKER_DETAIL = "Create Stock Ticker was removed, replaced, disconnected, or unloaded"
private const val STALE_BOILER_DETAIL = "Create boiler was removed, reconfigured, disconnected, or unloaded"

internal fun latchingValidity(check: () -> Boolean): () -> Boolean {
    var valid = true
    return {
        if (valid) valid = check()
        valid
    }
}

internal interface PumpAccess : CreateDeviceEndpoint {
    fun reversed(): Boolean

    fun setReversed(reversed: Boolean): Boolean
}

internal interface ClutchAccess : CreateDeviceEndpoint {
    fun connected(): Boolean

    fun setConnected(connected: Boolean): Boolean
}

private class PumpEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: PumpBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<PumpBlockEntity>(level, position, entity, reachable),
    PumpAccess {
    override fun reversed(): Boolean = entity.blockState.getValue(ProgrammablePumpBlock.REVERSED)

    override fun setReversed(reversed: Boolean): Boolean {
        val state = entity.blockState
        val updated = ProgrammablePumpBlock.withReversed(state, reversed)
        if (updated != state) level.setBlock(entity.blockPos, updated, Block.UPDATE_ALL)
        return reversed()
    }
}

private class ClutchEndpoint(
    level: ServerLevel,
    position: BlockPos,
    entity: ProgrammableClutchBlockEntity,
    reachable: () -> Boolean,
) : BoundCreateEndpoint<ProgrammableClutchBlockEntity>(level, position, entity, reachable),
    ClutchAccess,
    CompuktersLeasedPeripheralEndpoint {
    override fun acquire() = entity.acquire(this)

    override fun release() = entity.release(this)

    override fun connected(): Boolean = entity.connected()

    override fun setConnected(connected: Boolean): Boolean = entity.setConnected(this, connected)
}
