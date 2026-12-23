/*
 * The Compukters Developers
 * Copyright 2026 Vsevolod Petrov (lazyhat)
 * Licensed under the Apache License, Version 2.0.
 */
package ru.lazyhat.compukters.integration.create.gametest

import com.simibubi.create.AllBlocks
import com.simibubi.create.api.behaviour.display.DisplaySource
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity
import com.simibubi.create.content.trains.display.FlapDisplayBlock
import com.simibubi.create.content.trains.display.FlapDisplayBlockEntity
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate
import ru.lazyhat.compukters.impl.registry.CompuktersRegistry
import ru.lazyhat.compukters.integration.create.ComputerTextSource

@PrefixGameTestTemplate(false)
object ComputerTextGameTests {
    @JvmStatic
    @GameTest(batch = "create_display", template = "bastion/mobs/empty", templateNamespace = "minecraft", timeoutTicks = 100000)
    fun guestPublishesToSelectedBoardLine(helper: GameTestHelper) {
        val computer = BlockPos(2, 2, 2)
        val linkPos = computer.east()
        val boardPos = BlockPos(4, 2, 4)
        val gear = boardPos.east()
        helper.setBlock(computer, CompuktersRegistry.COMPUTER.get())
        helper.setBlock(linkPos, AllBlocks.DISPLAY_LINK.defaultState.setValue(DisplayLinkBlock.FACING, Direction.EAST))
        helper.setBlock(boardPos, AllBlocks.DISPLAY_BOARD.defaultState.setValue(FlapDisplayBlock.HORIZONTAL_FACING, Direction.NORTH))
        helper.setBlock(gear, AllBlocks.COGWHEEL.defaultState.setValue(BlockStateProperties.AXIS, Direction.Axis.Z))
        helper.setBlock(gear.south(), AllBlocks.CREATIVE_MOTOR.defaultState.setValue(DirectionalKineticBlock.FACING, Direction.NORTH))
        val link = helper.getBlockEntity(linkPos) as DisplayLinkBlockEntity
        val board = helper.getBlockEntity(boardPos) as FlapDisplayBlockEntity
        val sequence = helper.startSequence()
        sequence
            .thenExecute {
                (helper.getBlockEntity(gear.south()) as CreativeMotorBlockEntity).generatedSpeed.setValue(64)
                link.target(helper.absolutePos(boardPos))
                link.targetLine = 1
                link.activeSource = DisplaySource.getAll(helper.level, link.sourcePosition).single { it is ComputerTextSource }
            }.thenWaitUntil {
                helper.assertTrue(board.controller != null && board.isSpeedRequirementFulfilled, "Board requires a running drive")
            }.thenExecute {
                board.applyTextManually(0, Component.literal("KEEP"))
            }
        val guest = GuestComputerScenario(helper, computer)
        guest.prepare(
            sequence,
            """
            import compukter.terminal.Terminal
            import create.display.DisplayLink
            fun main() {
                DisplayLink.setText("64 RPM")
                var rejected = false
                try { DisplayLink.setText("first\nsecond") } catch (e: Exception) { rejected = true }
                check(rejected)
                Terminal.write("published\n")
                readln()
                DisplayLink.setText("")
                readln()
            }
            """.trimIndent(),
        )

        fun awaitLine(expected: String) {
            sequence.thenWaitUntil {
                helper.assertTrue(
                    board.lines[1]
                        .sections
                        .first()
                        .text
                        ?.string == expected,
                    "Expected board line 2 to read '$expected'",
                )
                helper.assertTrue(
                    board.lines[0]
                        .sections
                        .first()
                        .text
                        ?.string == "KEEP",
                    "Adjacent board line changed",
                )
            }
        }
        guest.awaitMarker(sequence, "published")
        awaitLine("64 RPM")
        guest.resume(sequence)
        awaitLine("")
        guest.stop(sequence)
        sequence.thenSucceed()
    }
}
