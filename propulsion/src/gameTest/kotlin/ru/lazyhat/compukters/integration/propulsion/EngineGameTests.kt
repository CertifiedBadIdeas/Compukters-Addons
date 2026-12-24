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

import dev.propulsionteam.propulsionsimulated.content.thruster.AbstractThrusterBlockEntity
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.block.entity.BlockEntity
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import ru.lazyhat.compukters.impl.registry.CompuktersRegistry
import ru.lazyhat.compukters.minecraft.peripheral.PeripheralConfiguratorSaveResult

@PrefixGameTestTemplate(false)
object EngineGameTests {
    @JvmStatic
    @GameTest(batch = "propulsion_multi", template = "bastion/mobs/empty", templateNamespace = "minecraft", timeoutTicks = 100_000)
    fun liquidMultiblock(helper: GameTestHelper) {
        multiblock(
            helper,
            2,
            "thruster",
            """
            import propulsion.thrusters.LiquidThruster
            fun main() {
                val engine = LiquidThruster.first()
                check(engine.width() == 2 && LiquidThruster.all().size == 1)
                engine.setThrottle(0.5)
                check(engine.state().throttle == 0.5)
                println("multi-ready")
                readln()
            }
            """.trimIndent(),
        )
    }

    @JvmStatic
    @GameTest(batch = "propulsion_ion_multi", template = "bastion/mobs/empty", templateNamespace = "minecraft", timeoutTicks = 100_000)
    fun ionMultiblock(helper: GameTestHelper) {
        multiblock(
            helper,
            3,
            "ion_thruster",
            """
            import propulsion.thrusters.IonThruster
            fun main() {
                val engine = IonThruster.first()
                check(engine.state().width == 3 && IonThruster.all().size == 1)
                engine.setThrottle(0.25)
                check(engine.state().throttle == 0.25)
                println("multi-ready")
                readln()
            }
            """.trimIndent(),
        )
    }

    private fun multiblock(
        helper: GameTestHelper,
        width: Int,
        id: String,
        program: String,
    ) {
        val computer = BlockPos(1, 2, 1)
        val engine = BlockPos(3, 2, 3)
        helper.setBlock(computer, CompuktersRegistry.COMPUTER.get())
        val block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("createpropulsion:$id"))
        val members = (0 until width).flatMap { x -> (0 until width).flatMap { y -> (0 until width).map { z -> engine.offset(x, y, z) } } }
        members.forEach { helper.setBlock(it, block) }
        val guest = GuestComputerScenario(helper, computer)
        val sequence = helper.startSequence()
        sequence.thenWaitUntil {
            fun resolve(pos: BlockPos) =
                if (id == "thruster") {
                    LiquidThrusterHost.resolve(helper.level, helper.absolutePos(pos))
                } else {
                    EngineKind.ION.resolve(helper.level, helper.absolutePos(pos)) as? AbstractThrusterBlockEntity
                }
            val controller = resolve(engine)
            helper.assertTrue(
                controller?.width == width &&
                    members.all {
                        resolve(it) === controller
                    },
                "No common $id controller",
            )
        }
        sequence.thenExecute {
            PeripheralNetworkGameTestFixtures.bind(helper, helper.absolutePos(computer), helper.absolutePos(engine))
        }
        guest.prepare(sequence, program)
        guest.awaitMarker(sequence, "multi-ready")
        guest.terminate(sequence)
        sequence.thenSucceed()
    }

    @JvmStatic
    @GameTest(batch = "propulsion_engines", template = "bastion/mobs/empty", templateNamespace = "minecraft", timeoutTicks = 100_000)
    fun nativeEngines(helper: GameTestHelper) {
        val pos = BlockPos(1, 2, 1)
        helper.setBlock(pos, CompuktersRegistry.COMPUTER.get())
        val devices =
            listOf("solid_fuel", "ion", "vector", "liquid_vector", "single_rcs", "rcs").mapIndexed { i, id ->
                val point = BlockPos(2 + i % 3 * 2, 2, 2 + i / 3 * 2)
                helper.setBlock(point, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("createpropulsion:${id}_thruster")))
                point
            }
        val sequence = helper.startSequence()
        val guest = GuestComputerScenario(helper, pos)
        sequence.thenExecuteAfter(6) {
            PeripheralNetworkGameTestFixtures.bind(helper, *listOf(pos, *devices.toTypedArray()).map(helper::absolutePos).toTypedArray())
            devices.forEachIndexed { i, p ->
                helper.assertTrue(
                    PeripheralNetworkGameTestFixtures.name(helper, helper.absolutePos(p), "e$i") ==
                        PeripheralConfiguratorSaveResult.NAMED_DEVICE,
                    "missing engine $i",
                )
            }
        }
        guest.prepare(sequence, PROGRAM)
        guest.awaitMarker(sequence, "engines-ready")
        sequence.thenExecuteAfter(10) {
            devices.forEach {
                helper.assertTrue(
                    PropulsionGuestIntegration.isControlled(helper.getBlockEntity(it)),
                    "missing engine lease $it",
                )
            }
        }
        // Save exact devices, unload the computer first and restore it last.
        sequence.thenExecute {
            val level = helper.level
            val copies =
                (listOf(pos) + devices).map {
                    val entity = helper.getBlockEntity<BlockEntity>(it)
                    val tag = entity.saveWithFullMetadata(level.registryAccess())
                    requireNotNull(BlockEntity.loadStatic(entity.blockPos, entity.blockState, tag, level.registryAccess()))
                }
            copies.forEach { level.removeBlockEntity(it.blockPos) }
            copies.asReversed().forEach(level::setBlockEntity)
        }
        sequence.thenWaitUntil {
            devices.forEach {
                helper.assertTrue(PropulsionGuestIntegration.isControlled(helper.getBlockEntity(it)), "lease not restored for $it")
            }
        }
        guest.awaitMarker(sequence, "engines-ready")
        guest.resume(sequence)
        guest.awaitMarker(sequence, "engines-done")
        guest.terminate(sequence)
        sequence.thenWaitUntil {
            devices.forEach { helper.assertTrue(!PropulsionGuestIntegration.isControlled(helper.getBlockEntity(it)), "leaked lease $it") }
        }
        sequence.thenSucceed()
    }

    private val PROGRAM =
        """
        import propulsion.thrusters.SolidFuelThruster
        import propulsion.thrusters.IonThruster
        import propulsion.thrusters.VectorThruster
        import propulsion.thrusters.LiquidVectorThruster
        import propulsion.thrusters.RcsThruster
        fun main() {
            val solid = SolidFuelThruster.named("e0")
            val ion = IonThruster.named("e1")
            val vector = VectorThruster.named("e2")
            val liquid = LiquidVectorThruster.named("e3")
            val single = RcsThruster.named("e4")
            val full = RcsThruster.named("e5")
            check(single.state().nozzleCount == 1 && full.state().nozzleCount == 4)
            var rejected = false
            try { single.setNozzle(1, 0.2) } catch (e: IllegalStateException) { rejected = true }
            check(rejected)
            solid.setThrottle(0.5)
            ion.setThrottle(0.25)
            vector.setVector(0.25, -0.5)
            liquid.setVector(-0.25, 0.5)
            vector.setThrottle(0.25)
            liquid.setThrottle(0.25)
            single.setThrottle(0.5)
            full.setNozzle(3, 0.75)
            println("engines-ready")
            readln()
            check(solid.state().throttle == 0.5)
            check(ion.state().throttle == 0.25 && ion.state().energyCapacityFe > 0)
            check(vector.state().targetVectorX == 0.25 && vector.state().targetVectorY == -0.5)
            check(liquid.state().targetVectorX == -0.25 && liquid.state().targetVectorY == 0.5)
            check(single.nozzle(0).throttle == 0.5)
            check(full.nozzle(3).throttle == 0.75 && full.nozzle(0).throttle == 0.0)
            full.close()
            println("engines-done")
            readln()
        }
        """.trimIndent()
}
