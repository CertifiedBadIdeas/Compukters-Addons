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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PropulsionCheckpointTest {
    @Test
    fun `command state round trips including optional overrides`() {
        val snapshot =
            PropulsionCheckpoint(
                listOf(ThrusterCommand(1, true, 0.7f, 45)),
                listOf(
                    ThrusterCommand(2, true, 0.8f, vectorX = -0.1f, vectorY = 0.2f, thrustOutput = 32000f),
                    ThrusterCommand(3, false, 0f),
                ),
            )
        assertEquals(snapshot, PropulsionCheckpoint.decode(snapshot.encode()))
        assertEquals(
            PropulsionCheckpoint(emptyList(), emptyList()),
            PropulsionCheckpoint.decode(PropulsionCheckpoint(emptyList(), emptyList()).encode()),
        )
    }

    @Test
    fun `malformed descriptors reject before restoration`() {
        val valid = PropulsionCheckpoint(listOf(ThrusterCommand(1, true, 0.5f, 20)), emptyList()).encode()
        assertFailsWith<IllegalArgumentException> { PropulsionCheckpoint.decode(valid + byteArrayOf(0)) }
        valid.indices.forEach { size -> assertFailsWith<IllegalArgumentException> { PropulsionCheckpoint.decode(valid.copyOf(size)) } }
        assertFailsWith<IllegalArgumentException> { PropulsionCheckpoint.decode(valid.copyOf().also { it[0] = 4 }) }
        assertFailsWith<IllegalArgumentException> { PropulsionCheckpoint.decode(valid.copyOf().also { it[12] = 2 }) }
        listOf(
            ThrusterCommand(0, true, 0f, 20),
            ThrusterCommand(1, true, Float.NaN, 20),
            ThrusterCommand(1, true, 2f, 20),
            ThrusterCommand(1, true, 0f, 101),
        ).forEach { command -> assertFailsWith<IllegalArgumentException> { PropulsionCheckpoint(listOf(command), emptyList()).encode() } }
        listOf(
            ThrusterCommand(1, true, 0f, vectorX = 0f),
            ThrusterCommand(1, true, 0f, vectorX = 2f, vectorY = 0f),
            ThrusterCommand(1, true, 0f, thrustOutput = Float.POSITIVE_INFINITY),
            ThrusterCommand(1, true, 0f, thrustOutput = -1f),
        ).forEach { command -> assertFailsWith<IllegalArgumentException> { PropulsionCheckpoint(emptyList(), listOf(command)).encode() } }
        assertFailsWith<IllegalArgumentException> {
            PropulsionCheckpoint(listOf(ThrusterCommand(1, true, 0f, 20)), listOf(ThrusterCommand(1, true, 0f))).encode()
        }
        assertFailsWith<IllegalArgumentException> {
            PropulsionCheckpoint(
                emptyList(),
                List(1025) { ThrusterCommand(it + 1, false, 0f) },
            ).encode()
        }
    }

    @Test
    fun `legacy creative checkpoints remain readable`() {
        val snapshot = PropulsionCheckpoint(listOf(ThrusterCommand(1, true, 0.5f, 20)), emptyList())
        // Version one had the same fields and two lists; version two adds the liquid command list.
        val old =
            snapshot
                .encode()
                .dropLast(8)
                .toByteArray()
                .also { it[0] = 1 }
        assertEquals(snapshot, PropulsionCheckpoint.decode(old))
    }

    @Test
    fun `liquid ownership round trips and cannot carry creative overrides`() {
        val snapshot = PropulsionCheckpoint(emptyList(), emptyList(), listOf(ThrusterCommand(7, true, 0.35f)))
        assertEquals(snapshot, PropulsionCheckpoint.decode(snapshot.encode()))
        assertFailsWith<IllegalArgumentException> {
            snapshot.copy(liquid = listOf(ThrusterCommand(7, true, 0.35f, thrustOutput = 10f))).encode()
        }
        assertFailsWith<IllegalArgumentException> {
            snapshot.copy(vector = listOf(ThrusterCommand(7, true, 0.35f))).encode()
        }
    }

    @Test
    fun `engine checkpoint retains partial nozzle control and independent steering`() {
        val vector = EngineCommand(2, 4, null, -0.5f, 0.25f, emptyList())
        val rcs = EngineCommand(3, 5, null, null, null, listOf(-1f, 0f, 0.8f, -1f))
        val snapshot = PropulsionCheckpoint(emptyList(), emptyList(), engines = listOf(vector, rcs))
        assertEquals(snapshot, PropulsionCheckpoint.decode(snapshot.encode()))
        assertFailsWith<IllegalArgumentException> { vector.copy(kind = 2) }
        assertFailsWith<IllegalArgumentException> { rcs.copy(nozzles = listOf(Float.NaN)) }
        assertFailsWith<IllegalArgumentException> { rcs.copy(nozzles = listOf(0f, 1f)) }
        assertFailsWith<IllegalArgumentException> { snapshot.copy(engines = listOf(vector, rcs.copy(handle = 2))) }
    }
}
