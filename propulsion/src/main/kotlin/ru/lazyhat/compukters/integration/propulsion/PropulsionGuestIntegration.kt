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

package ru.lazyhat.compukters.integration.propulsion

import dev.propulsionteam.propulsionsimulated.PropulsionConfig
import dev.propulsionteam.propulsionsimulated.content.heat.burners.liquid.LiquidBurnerBlockEntity
import dev.propulsionteam.propulsionsimulated.content.thruster.AbstractThrusterBlockEntity.ControlMode
import dev.propulsionteam.propulsionsimulated.content.thruster.thruster.ThrusterBlockEntity
import dev.propulsionteam.propulsionsimulated.content.thruster.thruster.creative_thruster.CreativeThrusterBlockEntity
import dev.propulsionteam.propulsionsimulated.content.thruster.vector_thruster.creative_vector_thruster.CreativeVectorThrusterBlockEntity
import net.minecraft.server.level.ServerLevel
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.server.ServerStoppedEvent
import net.neoforged.neoforge.event.tick.ServerTickEvent
import propulsion.CreativeThrusterState
import propulsion.CreativeVectorThrusterMount
import propulsion.CreativeVectorThrusterState
import propulsion.LiquidBurnerState
import propulsion.LiquidThrusterMount
import propulsion.LiquidThrusterState
import propulsion.PropulsionAddonContract
import propulsion.PropulsionCapabilityHandler
import ru.lazyhat.compukters.api.addon.AddonCallResult
import ru.lazyhat.compukters.api.addon.addonCompleted
import ru.lazyhat.compukters.api.addon.addonFailed
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersAddonHostFactory
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersAddonRegistry
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersComputerContext
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralAccessException
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralContract
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralDevice
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralProvider
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPersistentPeripheralEndpoint
import ru.lazyhat.compukters.lang.runtime.vm.HostFailureKind

internal object PropulsionGuestIntegration {
    private const val DEVICE_KEY = "creative_thruster"
    private val contract =
        CompuktersPeripheralContract("propulsion:creative_thruster", DEVICE_KEY, "propulsion.thrusters.CreativeThruster") { location ->
            controller(location.level, location.position)?.let { entity ->
                ThrusterHost.BoundThruster(entity) {
                    controller(location.level, location.position) === entity && location.isReachable()
                }
            }
        }
    private val leases = ThrusterControlLeases<CreativeThrusterBlockEntity>()
    private val vectorLeases = ThrusterControlLeases<CreativeVectorThrusterBlockEntity>()
    private val liquidLeases = ThrusterControlLeases<ThrusterBlockEntity>()

    @JvmStatic
    fun isControlled(entity: Any): Boolean =
        if (EngineHost.owned(entity)) {
            true
        } else {
            when (entity) {
                is CreativeThrusterBlockEntity -> leases.contains(entity)
                is CreativeVectorThrusterBlockEntity -> vectorLeases.contains(entity)
                is ThrusterBlockEntity -> liquidLeases.contains(entity)
                else -> false
            }
        }

    fun register() {
        CompuktersAddonRegistry.register(
            PropulsionAddonContract.guestApi(PropulsionGuestIntegration::class.java),
            CompuktersAddonHostFactory { computer -> PropulsionAddonContract.host(ThrusterHost(computer, leases)) },
            CompuktersPeripheralProvider { contact ->
                controller(contact.level, contact.position)?.let { CompuktersPeripheralDevice(it.blockPos, DEVICE_KEY) }
                    ?: VectorThrusterHost.resolve(contact.level, contact.position)?.let {
                        CompuktersPeripheralDevice(it.blockPos, VectorThrusterHost.DEVICE_KEY)
                    }
                    ?: LiquidThrusterHost.resolve(contact.level, contact.position)?.let {
                        CompuktersPeripheralDevice(it.blockPos, LiquidThrusterHost.DEVICE_KEY)
                    }
                    ?: EngineHost.discover(contact.level, contact.position)
                    ?: if (contact.level.hasChunkAt(contact.position)) {
                        (contact.level.getBlockEntity(contact.position) as? LiquidBurnerBlockEntity)
                            ?.takeUnless { it.isRemoved }
                            ?.let { CompuktersPeripheralDevice(it.blockPos, "liquid_burner") }
                    } else {
                        null
                    }
            },
            listOf(
                contract,
                VectorThrusterHost.contract,
                LiquidThrusterHost.contract,
                LiquidBurnerEndpoint.contract,
            ) + EngineHost.contracts,
        )
        NeoForge.EVENT_BUS.addListener<ServerTickEvent.Post> {
            leases.reap()
            vectorLeases.reap()
            liquidLeases.reap()
            EngineHost.reap()
        }
        NeoForge.EVENT_BUS.addListener<ServerStoppedEvent> {
            leases.releaseAll()
            vectorLeases.releaseAll()
            liquidLeases.releaseAll()
            EngineHost.stop()
        }
    }

    fun controller(
        level: ServerLevel,
        position: net.minecraft.core.BlockPos,
    ): CreativeThrusterBlockEntity? {
        if (!level.hasChunkAt(position)) return null
        val member = level.getBlockEntity(position) as? CreativeThrusterBlockEntity ?: return null
        val controller = member.controllerBE ?: return null
        if (!level.hasChunkAt(controller.blockPos) || controller.isRemoved ||
            level.getBlockEntity(controller.blockPos) !== controller
        ) {
            return null
        }
        return controller
    }

    internal class ThrusterHost(
        private val computer: CompuktersComputerContext,
        private val leases: ThrusterControlLeases<CreativeThrusterBlockEntity>,
    ) : PropulsionCapabilityHandler {
        internal class BoundThruster(
            val entity: CreativeThrusterBlockEntity,
            private val reachable: () -> Boolean,
        ) : CompuktersPersistentPeripheralEndpoint {
            override val identity: Any get() = entity
            override val persistentIdentity: String get() = (entity as TransientThrusterControl).`compukters$persistentIdentity`()

            private var stale = false

            override fun valid(): Boolean {
                if (!stale && !reachable()) stale = true
                return !stale
            }
        }

        private val vectorHost = VectorThrusterHost(computer, vectorLeases)
        private val liquidHost = LiquidThrusterHost(computer, liquidLeases)

        private val engines = EngineHost(computer)

        override fun liquidWidth(handle: Int) = liquidHost.width(handle)

        override fun solidMount(handle: Int) = engines.mount(EngineKind.SOLID_FUEL, handle)

        override fun solidState(handle: Int) = engines.state(EngineKind.SOLID_FUEL, handle)

        override fun solidSetThrottle(
            handle: Int,
            throttle: Double,
        ) = engines.setThrottle(EngineKind.SOLID_FUEL, handle, throttle)

        override fun solidClose(handle: Int) = engines.close(EngineKind.SOLID_FUEL, handle)

        override fun ionMount(handle: Int) = engines.mount(EngineKind.ION, handle)

        override fun ionState(handle: Int) = engines.state(EngineKind.ION, handle)

        override fun ionSetThrottle(
            handle: Int,
            throttle: Double,
        ) = engines.setThrottle(EngineKind.ION, handle, throttle)

        override fun ionClose(handle: Int) = engines.close(EngineKind.ION, handle)

        override fun ionVectorMount(handle: Int) = engines.mount(EngineKind.VECTOR, handle)

        override fun ionVectorState(handle: Int) = engines.state(EngineKind.VECTOR, handle)

        override fun ionVectorSetThrottle(
            handle: Int,
            throttle: Double,
        ) = engines.setThrottle(EngineKind.VECTOR, handle, throttle)

        override fun ionVectorClose(handle: Int) = engines.close(EngineKind.VECTOR, handle)

        override fun ionVectorSetVector(
            handle: Int,
            x: Double,
            y: Double,
        ) = engines.setVector(EngineKind.VECTOR, handle, x, y)

        override fun liquidVectorMount(handle: Int) = engines.mount(EngineKind.LIQUID_VECTOR, handle)

        override fun liquidVectorState(handle: Int) = engines.state(EngineKind.LIQUID_VECTOR, handle)

        override fun liquidVectorSetThrottle(
            handle: Int,
            throttle: Double,
        ) = engines.setThrottle(EngineKind.LIQUID_VECTOR, handle, throttle)

        override fun liquidVectorClose(handle: Int) = engines.close(EngineKind.LIQUID_VECTOR, handle)

        override fun liquidVectorSetVector(
            handle: Int,
            x: Double,
            y: Double,
        ) = engines.setVector(EngineKind.LIQUID_VECTOR, handle, x, y)

        override fun rcsMount(handle: Int) = engines.mount(EngineKind.RCS, handle)

        override fun rcsState(handle: Int) = engines.rcsState(EngineKind.RCS, handle)

        override fun rcsSetThrottle(
            handle: Int,
            throttle: Double,
        ) = engines.setThrottle(EngineKind.RCS, handle, throttle)

        override fun rcsClose(handle: Int) = engines.close(EngineKind.RCS, handle)

        override fun rcsNozzle(
            handle: Int,
            index: Int,
        ) = engines.nozzle(EngineKind.RCS, handle, index)

        override fun rcsSetNozzle(
            handle: Int,
            index: Int,
            throttle: Double,
        ) = engines.setNozzle(EngineKind.RCS, handle, index, throttle)

        override fun burnerState(handle: Int): AddonCallResult<LiquidBurnerState> {
            checkThread()
            return try {
                addonCompleted(computer.peripheral(LiquidBurnerEndpoint.contract, handle).state())
            } catch (failure: CompuktersPeripheralAccessException) {
                addonFailed(failure.kind, failure.message)
            }
        }

        internal fun liquidAcquire(name: String): AddonCallResult<Int> = liquidHost.acquire(name)

        override fun liquidMount(handle: Int): AddonCallResult<LiquidThrusterMount> = liquidHost.mount(handle)

        override fun liquidState(handle: Int): AddonCallResult<LiquidThrusterState> = liquidHost.state(handle)

        override fun liquidSetThrottle(
            handle: Int,
            throttle: Double,
        ): AddonCallResult<Unit> = liquidHost.setThrottle(handle, throttle)

        override fun liquidClose(handle: Int): AddonCallResult<Unit> = liquidHost.close(handle)

        internal fun vectorAcquire(name: String): AddonCallResult<Int> = vectorHost.acquire(name)

        override fun vectorMount(handle: Int): AddonCallResult<CreativeVectorThrusterMount> = vectorHost.mount(handle)

        override fun vectorState(handle: Int): AddonCallResult<CreativeVectorThrusterState> = vectorHost.state(handle)

        override fun vectorSetThrottle(
            handle: Int,
            throttle: Double,
        ): AddonCallResult<Unit> = vectorHost.setThrottle(handle, throttle)

        override fun vectorSetVector(
            handle: Int,
            x: Double,
            y: Double,
        ): AddonCallResult<Unit> = vectorHost.setVector(handle, x, y)

        override fun vectorSetThrustPn(
            handle: Int,
            thrust: Double,
        ): AddonCallResult<Unit> = vectorHost.setThrustPn(handle, thrust)

        override fun vectorClearThrustOverride(handle: Int): AddonCallResult<Unit> = vectorHost.clearThrustOverride(handle)

        override fun vectorClose(handle: Int): AddonCallResult<Unit> = vectorHost.close(handle)

        private val handles = mutableMapOf<Int, BoundThruster>()

        internal fun acquire(name: String): AddonCallResult<Int> {
            checkThread()
            return try {
                val handle = computer.peripheralNamed(contract, name)
                if (handle == 0) unavailable() else addonCompleted(handle)
            } catch (failure: CompuktersPeripheralAccessException) {
                addonFailed(failure.kind, failure.message)
            }
        }

        override fun state(handle: Int): AddonCallResult<CreativeThrusterState> =
            withHandle(handle) { bound ->
                val entity = bound.entity
                addonCompleted(
                    CreativeThrusterState(
                        computer.level.gameTime,
                        entity.throttle.toDouble(),
                        entity.effectiveThrottle.toDouble(),
                        entity.thrustConfig + 1,
                        entity.targetThrustNewtons.toDouble(), // Pinned 2.1 returns configured pN despite this method's name.
                        entity.currentThrust.toDouble() / PropulsionConfig.getThrustUnitsPerPnOrDefault(),
                        entity.startupProgress.toDouble(),
                        entity.isActive,
                        entity.isStartingUp,
                        entity.isFadingOut,
                        entity.width,
                        entity.unobstructedBlocks,
                    ),
                )
            }

        override fun setThrottle(
            handle: Int,
            throttle: Double,
        ): AddonCallResult<Unit> {
            if (!throttle.isFinite() || throttle !in 0.0..1.0) return invalidInput()
            return mutate(handle) { entity ->
                entity.setDigitalInput(throttle.toFloat())
                entity.setControlMode(ControlMode.PERIPHERAL)
            }
        }

        override fun setThrustPercent(
            handle: Int,
            percent: Int,
        ): AddonCallResult<Unit> {
            if (percent !in 1..100) return invalidInput()
            return mutate(handle) { it.setThrustConfig(percent - 1) }
        }

        override fun close(handle: Int): AddonCallResult<Unit> =
            withHandle(handle) { bound ->
                computer.closePeripheral(contract, handle)
                handles.remove(handle)
                leases.release(bound.entity, this)
                addonCompleted(Unit)
            }

        override fun checkpoint(): ByteArray {
            checkThread()
            val ordinary =
                handles.entries.sortedBy { it.key }.distinctBy { it.value.entity }.mapNotNull { (handle, bound) ->
                    if (!leases.ownedBy(bound.entity, this)) return@mapNotNull null
                    val control = bound.entity as TransientThrusterControl
                    ThrusterCommand(
                        handle,
                        control.`compukters$peripheralMode`(),
                        control.`compukters$digitalInput`(),
                        bound.entity.thrustConfig + 1,
                    )
                }
            return PropulsionCheckpoint(ordinary, vectorHost.checkpoint(), liquidHost.checkpoint(), engines.checkpoint()).encode()
        }

        override fun restoreCheckpoint(state: ByteArray) {
            checkThread()
            val saved = PropulsionCheckpoint.decode(state)
            reset()
            try {
                saved.ordinary.forEach { command ->
                    val bound =
                        try {
                            computer.peripheral(contract, command.handle)
                        } catch (failure: CompuktersPeripheralAccessException) {
                            if (failure.kind != HostFailureKind.INPUT_OUTPUT) throw failure
                            return@forEach // The shared session preserves a stale handle for a missing/replaced engine.
                        }
                    require(bound.entity.computerBehaviour?.hasAttachedComputer() != true) { "Thruster controlled by ComputerCraft" }
                    require(leases.claim(bound.entity, this, bound::valid) { restoreRedstone(bound.entity) }) {
                        "Thruster controlled by another program"
                    }
                    handles[command.handle] = bound
                    bound.entity.setDigitalInput(command.digitalInput)
                    bound.entity.setControlMode(if (command.peripheralMode) ControlMode.PERIPHERAL else ControlMode.NORMAL)
                    bound.entity.setThrustConfig(command.thrustPercent - 1)
                    bound.entity.setChanged()
                }
                vectorHost.restoreCheckpoint(saved.vector)
                liquidHost.restoreCheckpoint(saved.liquid)
                engines.restore(saved.engines)
            } catch (failure: Exception) {
                runCatching(::reset).onFailure(failure::addSuppressed)
                throw failure
            }
        }

        override fun reset() {
            checkThread()
            try {
                leases.releaseOwner(this)
            } finally {
                try {
                    try {
                        vectorHost.reset()
                    } finally {
                        try {
                            liquidHost.reset()
                        } finally {
                            engines.reset()
                        }
                    }
                } finally {
                    handles.clear()
                }
            }
        }

        private fun mutate(
            handle: Int,
            action: (CreativeThrusterBlockEntity) -> Unit,
        ): AddonCallResult<Unit> =
            withHandle(handle) { bound ->
                val entity = bound.entity
                if (entity.computerBehaviour?.hasAttachedComputer() == true) {
                    return@withHandle addonFailed(HostFailureKind.OTHER, "Creative Thruster is controlled by ComputerCraft")
                }
                val claimed = leases.claim(entity, this, bound::valid) { restoreRedstone(entity) }
                if (!claimed) return@withHandle addonFailed(HostFailureKind.OTHER, "Creative Thruster is controlled by another program")
                action(entity)
                addonCompleted(Unit)
            }

        private fun <T> withHandle(
            handle: Int,
            action: (BoundThruster) -> AddonCallResult<T>,
        ): AddonCallResult<T> {
            checkThread()
            val bound =
                try {
                    computer.peripheral(contract, handle)
                } catch (failure: CompuktersPeripheralAccessException) {
                    handles.remove(handle)?.let { leases.release(it.entity, this) }
                    return addonFailed(failure.kind, failure.message)
                }
            handles[handle] = bound
            if (!bound.valid()) {
                leases.release(bound.entity, this)
                handles.remove(handle)
                return unavailable()
            }
            return action(bound)
        }

        private fun checkThread() = check(computer.level.server.isSameThread) { "Thrusters require the server thread" }

        private fun unavailable() =
            addonFailed(HostFailureKind.UNAVAILABLE, "Creative Thruster handle is closed, disconnected, replaced or unloaded")

        private fun invalidInput() = addonFailed(HostFailureKind.OTHER, "Invalid Creative Thruster command value")

        private fun restoreRedstone(entity: CreativeThrusterBlockEntity) {
            // An attached CC peripheral owns its own detach policy; do not overwrite its commands.
            if (entity.computerBehaviour?.hasAttachedComputer() == true) return
            (entity as TransientThrusterControl).`compukters$clearProgramPower`()
            entity.setControlMode(ControlMode.NORMAL)
            val level = entity.level
            if (level != null && level.hasChunkAt(entity.blockPos)) entity.setRedstoneInput(level.getBestNeighborSignal(entity.blockPos))
            entity.updateThrust(entity.blockState)
            entity.setChanged()
        }
    }
}
