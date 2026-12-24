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
import dev.propulsionteam.propulsionsimulated.content.thruster.AbstractThrusterBlockEntity
import dev.propulsionteam.propulsionsimulated.content.thruster.AbstractThrusterBlockEntity.ControlMode
import dev.propulsionteam.propulsionsimulated.content.thruster.ion_thruster.IonThrusterBlockEntity
import dev.propulsionteam.propulsionsimulated.content.thruster.rcs_thruster.RcsOrientation
import dev.propulsionteam.propulsionsimulated.content.thruster.rcs_thruster.RcsThrusterBlock
import dev.propulsionteam.propulsionsimulated.content.thruster.rcs_thruster.RcsThrusterBlockEntity
import dev.propulsionteam.propulsionsimulated.content.thruster.solid_fuel_thruster.SolidFuelThrusterBlockEntity
import dev.propulsionteam.propulsionsimulated.content.thruster.vector_thruster.VectorThrusterBlockEntity
import dev.propulsionteam.propulsionsimulated.content.thruster.vector_thruster.liquid_vector_thruster.LiquidVectorThrusterBlockEntity
import dev.ryanhcode.sable.Sable
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.entity.BlockEntity
import net.neoforged.neoforge.fluids.FluidStack
import propulsion.EngineState
import propulsion.RcsNozzle
import propulsion.RcsState
import propulsion.ThrusterMount
import ru.lazyhat.compukters.api.addon.AddonCallResult
import ru.lazyhat.compukters.api.addon.addonCompleted
import ru.lazyhat.compukters.api.addon.addonFailed
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersComputerContext
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralAccessException
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralContract
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPeripheralDevice
import ru.lazyhat.compukters.api.addon.minecraft.CompuktersPersistentPeripheralEndpoint
import ru.lazyhat.compukters.lang.runtime.vm.HostFailureKind

internal enum class EngineKind(
    val id: Int,
    val key: String,
    guest: String,
    val type: Class<out BlockEntity>,
) {
    SOLID_FUEL(1, "solid_fuel_thruster", "SolidFuel", SolidFuelThrusterBlockEntity::class.java),
    ION(2, "ion_thruster", "Ion", IonThrusterBlockEntity::class.java),
    VECTOR(3, "vector_thruster", "Vector", VectorThrusterBlockEntity::class.java),
    LIQUID_VECTOR(4, "liquid_vector_thruster", "LiquidVector", LiquidVectorThrusterBlockEntity::class.java),
    RCS(5, "rcs_thruster", "Rcs", RcsThrusterBlockEntity::class.java),
    ;

    val contract =
        CompuktersPeripheralContract("propulsion:$key", key, "propulsion.thrusters.${guest}Thruster") { location ->
            resolve(location.level, location.position)?.let { entity ->
                EngineEndpoint(this, entity) { resolve(location.level, location.position) === entity && location.isReachable() }
            }
        }

    fun resolve(
        level: ServerLevel,
        pos: BlockPos,
    ): BlockEntity? {
        if (!level.hasChunkAt(pos)) return null
        val member = level.getBlockEntity(pos) ?: return null
        // Ion, vector and creative variants share upstream base classes but have different contracts.
        if (member.javaClass != type || member.isRemoved) return null
        if (member !is AbstractThrusterBlockEntity) return member
        val controller = member.controllerBE ?: return null
        return controller.takeIf {
            it.javaClass == type && it.isController && !it.isRemoved && level.hasChunkAt(it.blockPos) &&
                level.getBlockEntity(it.blockPos) === it
        }
    }
}

internal class EngineEndpoint(
    val kind: EngineKind,
    val entity: BlockEntity,
    private val reachable: () -> Boolean,
) : CompuktersPersistentPeripheralEndpoint {
    override val identity: Any get() = entity
    override val persistentIdentity: String get() =
        if (entity is RcsThrusterBlockEntity) {
            (entity as RcsControl).`compukters$identity`()
        } else {
            (entity as TransientThrusterControl)
                .`compukters$persistentIdentity`()
        }
    private var stale = false

    override fun valid(): Boolean {
        if (!stale && !reachable()) stale = true
        return !stale
    }

    fun attached() =
        if (entity is RcsThrusterBlockEntity) {
            entity.computerBehaviour?.hasAttachedComputer() == true
        } else {
            (entity as AbstractThrusterBlockEntity).computerBehaviour?.hasAttachedComputer() ==
                true
        }

    fun release() {
        if (attached()) return
        if (entity is RcsThrusterBlockEntity) {
            entity.clearOverrides()
            return
        }
        val engine = entity as AbstractThrusterBlockEntity
        (engine as? VectorThrusterControl)?.`compukters$clearVector`()
        (engine as TransientThrusterControl).`compukters$clearProgramPower`()
        engine.setControlMode(ControlMode.NORMAL)
        engine.level?.let { if (it.hasChunkAt(engine.blockPos)) engine.setRedstoneInput(it.getBestNeighborSignal(engine.blockPos)) }
        engine.setChanged()
    }
}

private val RcsThrusterBlockEntity.count get() = if (isSingle) 1 else 4

private fun RcsThrusterBlockEntity.force(index: Int) =
    RcsOrientation.direction(RcsOrientation.exhaust(isSingle, index), RcsThrusterBlock.normal(blockState)).opposite

private fun FluidStack.id() = if (isEmpty) "" else BuiltInRegistries.FLUID.getKey(fluid).toString()

private fun AbstractThrusterBlockEntity.throttle(value: Float) {
    if (value == 0f) (this as TransientThrusterControl).`compukters$clearProgramPower`() else setDigitalInput(value)
    setControlMode(ControlMode.PERIPHERAL)
}

internal class EngineHost(
    private val computer: CompuktersComputerContext,
) {
    private val handles = mutableMapOf<Int, EngineEndpoint>()

    private fun invalid(message: String) = addonFailed(HostFailureKind.OTHER, message)

    private fun claim(bound: EngineEndpoint) =
        !bound.attached() && leases.claim(bound.entity, this, { bound.valid() && !bound.attached() }, bound::release)

    private fun <T> access(
        kind: EngineKind,
        handle: Int,
        action: (EngineEndpoint) -> AddonCallResult<T>,
    ): AddonCallResult<T> {
        check(computer.level.server.isSameThread)
        val bound =
            try {
                computer.peripheral(kind.contract, handle)
            } catch (e: CompuktersPeripheralAccessException) {
                if (handles[handle]?.kind == kind) handles.remove(handle)?.let { leases.release(it.entity, this) }
                return addonFailed(e.kind, e.message)
            }
        if (!bound.valid()) {
            leases.release(bound.entity, this)
            handles.remove(handle)
            return addonFailed(HostFailureKind.UNAVAILABLE, "Thruster disconnected")
        }
        handles[handle] = bound
        return action(bound)
    }

    fun mount(
        kind: EngineKind,
        handle: Int,
    ) = access(kind, handle) { bound ->
        val e = bound.entity
        val body = Sable.HELPER.getContaining(computer.level, computer.position)
        if (body !==
            Sable.HELPER.getContaining(computer.level, e.blockPos)
        ) {
            return@access invalid("Thruster and computer are on different constructions")
        }
        val offset = e.blockPos.subtract(computer.position)
        val force = if (e is RcsThrusterBlockEntity) e.force(0) else (e as AbstractThrusterBlockEntity).facing
        addonCompleted(ThrusterMount(body?.uniqueId?.toString() ?: "", offset.x, offset.y, offset.z, force.stepX, force.stepY, force.stepZ))
    }

    fun state(
        kind: EngineKind,
        handle: Int,
    ) = access(kind, handle) { bound ->
        val e = bound.entity as AbstractThrusterBlockEntity
        val vector = e as? VectorThrusterBlockEntity
        val ion = (e as? IonThrusterBlockEntity)?.takeIf { e.isIon }
        val solid = e as? SolidFuelThrusterBlockEntity
        val item = solid?.burningFuel?.takeUnless { it.isEmpty } ?: solid?.fuelStack
        val fuel = if (item != null && !item.isEmpty) BuiltInRegistries.ITEM.getKey(item.item).toString() else e.fluidStack().id()
        val scale = PropulsionConfig.getThrustUnitsPerPnOrDefault()
        addonCompleted(
            EngineState(
                computer.level.gameTime,
                e.width,
                e.throttle.toDouble(),
                e.effectiveThrottle.toDouble(),
                e.currentThrust / scale,
                e.maxThrustPn / scale,
                e.startupProgress.toDouble(),
                e.isActive,
                fuel,
                e.fuelAmountMb,
                e.fuelCapacityMb,
                solid?.displayBurnTimeRemaining ?: 0,
                ion?.energyStoredFe ?: 0,
                ion?.totalEnergyCapacityForComputer ?: 0,
                vector?.targetVectorX?.toDouble() ?: 0.0,
                vector?.targetVectorY?.toDouble() ?: 0.0,
                vector?.currentVectorX?.toDouble() ?: 0.0,
                vector?.currentVectorY?.toDouble() ?: 0.0,
            ),
        )
    }

    fun rcsState(
        kind: EngineKind,
        handle: Int,
    ) = access(kind, handle) { bound ->
        val e = bound.entity as RcsThrusterBlockEntity
        val tank = e.tank.primaryHandler
        addonCompleted(
            RcsState(computer.level.gameTime, e.count, e.isBoosted, e.currentThrust(), tank.fluid.id(), tank.fluidAmount, tank.capacity),
        )
    }

    fun nozzle(
        kind: EngineKind,
        handle: Int,
        index: Int,
    ) = access(kind, handle) { bound ->
        val e = bound.entity as RcsThrusterBlockEntity
        if (index !in 0 until e.count) return@access invalid("No such RCS nozzle")
        val force = e.force(index)
        addonCompleted(
            RcsNozzle(e.getNozzlePower(index).toDouble(), e.nozzleThrust(index), e.isFiring(index), force.stepX, force.stepY, force.stepZ),
        )
    }

    fun setNozzle(
        kind: EngineKind,
        handle: Int,
        index: Int,
        throttle: Double,
    ) = access(kind, handle) { bound ->
        val e = bound.entity as RcsThrusterBlockEntity
        if (index !in 0 until e.count || throttle !in 0.0..1.0) return@access invalid("Invalid RCS nozzle or throttle")
        if (!claim(bound)) return@access invalid("Thruster already controlled")
        e.setNozzleOverride(index, throttle.toFloat())
        addonCompleted(Unit)
    }

    fun setThrottle(
        kind: EngineKind,
        handle: Int,
        throttle: Double,
    ) = access(kind, handle) { bound ->
        if (throttle !in 0.0..1.0) return@access invalid("Invalid throttle")
        if (!claim(bound)) return@access invalid("Thruster already controlled")
        val e = bound.entity
        if (e is RcsThrusterBlockEntity) {
            repeat(e.count) { e.setNozzleOverride(it, throttle.toFloat()) }
        } else {
            (e as AbstractThrusterBlockEntity).throttle(throttle.toFloat())
        }
        addonCompleted(Unit)
    }

    fun setVector(
        kind: EngineKind,
        handle: Int,
        x: Double,
        y: Double,
    ) = access(kind, handle) { bound ->
        if (x !in -1.0..1.0 || y !in -1.0..1.0) return@access invalid("Invalid steering coordinates")
        if (!claim(bound)) return@access invalid("Thruster already controlled")
        (bound.entity as VectorThrusterControl).`compukters$setVector`(x.toFloat(), y.toFloat())
        addonCompleted(Unit)
    }

    fun close(
        kind: EngineKind,
        handle: Int,
    ) = access(kind, handle) { bound ->
        computer.closePeripheral(kind.contract, handle)
        handles.remove(handle)
        leases.release(bound.entity, this)
        addonCompleted(Unit)
    }

    fun reset() {
        try {
            leases.releaseOwner(this)
        } finally {
            handles.clear()
        }
    }

    fun checkpoint() =
        handles.entries.sortedBy { it.key }.distinctBy { it.value.entity }.mapNotNull { (handle, bound) ->
            val e = bound.entity
            if (!leases.ownedBy(e, this)) return@mapNotNull null
            if (e is RcsThrusterBlockEntity) {
                val control = e as RcsControl
                EngineCommand(handle, bound.kind.id, null, null, null, List(e.count) { control.`compukters$override`(it) })
            } else {
                val control = e as TransientThrusterControl
                val v = (e as? VectorThrusterBlockEntity)?.takeIf { (it as VectorThrusterControl).`compukters$hasVectorOverride`() }
                EngineCommand(
                    handle,
                    bound.kind.id,
                    control.`compukters$digitalInput`().takeIf {
                        control.`compukters$peripheralMode`()
                    },
                    v?.targetVectorX,
                    v?.targetVectorY,
                    emptyList(),
                )
            }
        }

    fun restore(commands: List<EngineCommand>) {
        for (command in commands) {
            val kind = EngineKind.entries.single { it.id == command.kind }
            val bound =
                try {
                    computer.peripheral(kind.contract, command.handle)
                } catch (e: CompuktersPeripheralAccessException) {
                    if (e.kind == HostFailureKind.INPUT_OUTPUT) continue
                    throw e
                }
            require(bound.valid() && claim(bound)) { "Cannot reclaim thruster" }
            handles[command.handle] = bound
            val e = bound.entity
            if (e is RcsThrusterBlockEntity) {
                require(command.nozzles.size == e.count)
                command.nozzles.forEachIndexed { i, p -> if (p >= 0f) e.setNozzleOverride(i, p) }
            } else {
                command.throttle?.let { (e as AbstractThrusterBlockEntity).throttle(it) }
                command.x?.let { (e as VectorThrusterControl).`compukters$setVector`(it, requireNotNull(command.y)) }
            }
        }
    }

    companion object {
        private val leases = ThrusterControlLeases<BlockEntity>()
        val contracts = EngineKind.entries.map { it.contract }

        fun owned(entity: Any) = entity is BlockEntity && leases.contains(entity)

        fun reap() = leases.reap()

        fun stop() = leases.releaseAll()

        fun discover(
            level: ServerLevel,
            pos: BlockPos,
        ): CompuktersPeripheralDevice? {
            if (!level.hasChunkAt(pos)) return null
            val type = level.getBlockEntity(pos)?.javaClass ?: return null
            val kind = EngineKind.entries.firstOrNull { it.type == type } ?: return null
            return kind.resolve(level, pos)?.let { CompuktersPeripheralDevice(it.blockPos, kind.key) }
        }
    }
}
