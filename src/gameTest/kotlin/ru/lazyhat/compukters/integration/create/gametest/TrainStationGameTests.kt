/*
 * The Compukters Developers
 * Copyright 2026 Vsevolod Petrov (lazyhat)
 * Licensed under the Apache License, Version 2.0.
 */
package ru.lazyhat.compukters.integration.create.gametest

import com.simibubi.create.AllBlocks
import com.simibubi.create.api.behaviour.display.DisplaySource
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity
import com.simibubi.create.content.kinetics.belt.item.BeltConnectorItem
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats
import com.simibubi.create.content.trains.entity.Train
import com.simibubi.create.content.trains.station.StationBlockEntity
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtUtils
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import ru.lazyhat.compukters.impl.registry.CompuktersRegistry
import ru.lazyhat.compukters.integration.create.ComputerTextSource
import ru.lazyhat.compukters.integration.create.actuators.ProgrammableActuators
import java.util.UUID

@PrefixGameTestTemplate(false)
object TrainStationGameTests {
    @JvmStatic
    @GameTest(batch = "create_trains", template = "bastion/mobs/empty", templateNamespace = "minecraft", timeoutTicks = 1_000_000)
    fun cargoUuidControlsLoadingBelt(helper: GameTestHelper) {
        val computer = BlockPos(2, 3, 3)
        val stationPos = BlockPos(5, 2, 3)
        val track = stationPos.west()
        val clutch = BlockPos(2, 2, 1)
        val belt = clutch.east()
        val end = belt.south(2)
        val shaft = AllBlocks.SHAFT.defaultState.setValue(BlockStateProperties.AXIS, Direction.Axis.X)
        helper.setBlock(computer, CompuktersRegistry.COMPUTER.get())
        helper.setBlock(computer.above(), AllBlocks.DISPLAY_LINK.defaultState.setValue(DisplayLinkBlock.FACING, Direction.UP))
        helper.setBlock(stationPos, AllBlocks.TRACK_STATION.get())
        helper.setBlock(
            clutch,
            ProgrammableActuators.CLUTCH
                .get()
                .defaultBlockState()
                .setValue(BlockStateProperties.AXIS, Direction.Axis.X),
        )
        helper.setBlock(clutch.west(), AllBlocks.CREATIVE_MOTOR.defaultState.setValue(DirectionalKineticBlock.FACING, Direction.EAST))
        helper.setBlock(belt, shaft)
        helper.setBlock(end, shaft)
        BeltConnectorItem.createBelts(helper.level, helper.absolutePos(belt), helper.absolutePos(end))

        val entity = helper.getBlockEntity(stationPos) as StationBlockEntity
        val link = helper.getBlockEntity(computer.above()) as DisplayLinkBlockEntity
        val text = DisplaySource.getAll(helper.level, link.sourcePosition).filterIsInstance<ComputerTextSource>().single()
        val context = DisplayLinkContext(helper.level, link)
        val guest = GuestComputerScenario(helper, computer)
        val sequence = helper.startSequence()

        fun awaitState(
            line: String,
            moving: Boolean,
        ) {
            sequence.thenWaitUntil {
                val actual = text.provideText(context, DisplayTargetStats(1, 256, null)).single().string
                helper.assertTrue(actual == line, "Expected '$line', computer published '$actual'")
                val speed = (helper.getBlockEntity(belt) as BeltBlockEntity).speed
                helper.assertTrue((speed != 0f) == moving, "Belt speed was $speed for '$line'")
            }
        }

        val cargoId = UUID.randomUUID()
        lateinit var cargo: Train
        lateinit var passenger: Train
        sequence.thenExecuteAfter(5) {
            PeripheralNetworkGameTestFixtures.bind(helper, *listOf(computer, stationPos, clutch).map(helper::absolutePos).toTypedArray())
            CreatePeripheralGameTests.nameDevice(helper, stationPos, "platform")
            CreatePeripheralGameTests.nameDevice(helper, clutch, "loader")
            (helper.getBlockEntity(clutch.west()) as CreativeMotorBlockEntity).generatedSpeed.setValue(32)
        }
        val example =
            checkNotNull(
                javaClass.getResourceAsStream("/gametest/station-loading/main.kt"),
            ).bufferedReader().use { it.readText() }
        guest.prepare(sequence, example, cargoId.toString())
        awaitState("NO TRACK", false)
        sequence
            .thenExecute {
                for (offset in -3..3) {
                    val pos = track.south(offset)
                    helper.setBlock(pos.below(), Blocks.STONE)
                    helper.setBlock(pos, AllBlocks.TRACK.get())
                }
                val config = CompoundTag()
                config.put("TargetTrack", NbtUtils.writeBlockPos(helper.absolutePos(track).subtract(helper.absolutePos(stationPos))))
                config.putBoolean("TargetDirection", true)
                entity.edgePoint.read(config, helper.level.registryAccess(), false)
            }.thenWaitUntil {
                helper.assertTrue(entity.station != null, "Station has not joined the track graph")
            }.thenExecute {
                val station = checkNotNull(entity.station)
                station.name = "Yard"
                val graph = checkNotNull(entity.edgePoint.determineGraphLocation()).graph

                fun train(id: UUID) =
                    Train(id, UUID.randomUUID(), graph, emptyList(), emptyList(), false, 0).also {
                        it.name = Component.literal("Local")
                    }
                cargo = train(cargoId)
                passenger = train(UUID.randomUUID())
            }
        awaitState("Yard | PLATFORM CLEAR", false)
        sequence.thenExecute {
            val station = checkNotNull(entity.station)
            station.reserveFor(passenger)
            passenger.arriveAt(station)
        }
        awaitState("Yard | AT PLATFORM Local", false)
        sequence.thenExecute {
            passenger.leaveStation()
            val station = checkNotNull(entity.station)
            cargo.navigation.destination = station
            cargo.navigation.distanceToDestination = 12.0
            station.reserveFor(cargo)
        }
        awaitState("Yard | APPROACHING Local", false)
        sequence.thenExecute { cargo.arriveAt(checkNotNull(entity.station)) }
        awaitState("Yard | LOADING Local", true)
        sequence.thenExecute { cargo.name = Component.literal("Freight") }
        awaitState("Yard | LOADING Freight", true)
        sequence.thenExecute { cargo.leaveStation() }
        awaitState("Yard | PLATFORM CLEAR", false)
        guest.stop(sequence)
        sequence.thenSucceed()
    }
}
