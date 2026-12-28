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

package propulsion.thrusters

import ru.lazyhat.compukters.api.contracts.Controlled
import ru.lazyhat.compukters.api.contracts.DoubleRange
import ru.lazyhat.compukters.api.contracts.GuestCall
import ru.lazyhat.compukters.api.contracts.GuestDevice
import ru.lazyhat.compukters.api.contracts.IntRange

value class ThrusterMount(
    val constructionId: String,
    val offsetX: Int,
    val offsetY: Int,
    val offsetZ: Int,
    val forceX: Int,
    val forceY: Int,
    val forceZ: Int,
)

/** Only fields for installed hardware are populated. Empty fuel ID means an empty tank or slot. */
value class EngineState(
    val gameTick: Long,
    val width: Int,
    val throttle: Double,
    val effectiveThrottle: Double,
    val currentThrustPn: Double,
    val maxThrustPn: Double,
    val startupProgress: Double,
    val active: Boolean,
    val fuel: String,
    val fuelAmountMb: Int,
    val fuelCapacityMb: Int,
    val burnTicks: Int,
    val energyFe: Int,
    val energyCapacityFe: Int,
    val targetVectorX: Double,
    val targetVectorY: Double,
    val currentVectorX: Double,
    val currentVectorY: Double,
)

value class RcsState(
    val gameTick: Long,
    val nozzleCount: Int,
    val boosted: Boolean,
    val currentThrustPn: Double,
    val fuel: String,
    val fuelAmountMb: Int,
    val fuelCapacityMb: Int,
)

value class RcsNozzle(
    val throttle: Double,
    val currentThrustPn: Double,
    val firing: Boolean,
    val forceX: Int,
    val forceY: Int,
    val forceZ: Int,
)

@GuestDevice("propulsion:solid_fuel_thruster", bindings = "SolidFuelEngineBindings")
interface SolidFuelThruster {
    @GuestCall(binding = "solidMount")
    fun mount(): ThrusterMount

    @GuestCall(binding = "solidState")
    fun state(): EngineState

    @Controlled
    @GuestCall(binding = "solidSetThrottle")
    fun setThrottle(@DoubleRange(min = 0.0, max = 1.0) throttle: Double): Unit

    @GuestCall(binding = "solidClose")
    fun close(): Unit
}

@GuestDevice("propulsion:ion_thruster", bindings = "IonEngineBindings")
interface IonThruster {
    @GuestCall(binding = "ionMount")
    fun mount(): ThrusterMount

    @GuestCall(binding = "ionState")
    fun state(): EngineState

    @Controlled
    @GuestCall(binding = "ionSetThrottle")
    fun setThrottle(@DoubleRange(min = 0.0, max = 1.0) throttle: Double): Unit

    @GuestCall(binding = "ionClose")
    fun close(): Unit
}

@GuestDevice("propulsion:vector_thruster", bindings = "VectorEngineBindings")
interface VectorThruster {
    @GuestCall(binding = "ionVectorMount")
    fun mount(): ThrusterMount

    @GuestCall(binding = "ionVectorState")
    fun state(): EngineState

    @Controlled
    @GuestCall(binding = "ionVectorSetThrottle")
    fun setThrottle(@DoubleRange(min = 0.0, max = 1.0) throttle: Double): Unit

    @Controlled
    @GuestCall(binding = "ionVectorSetVector")
    fun setVector(
        @DoubleRange(min = -1.0, max = 1.0) x: Double,
        @DoubleRange(min = -1.0, max = 1.0) y: Double,
    ): Unit

    @GuestCall(binding = "ionVectorClose")
    fun close(): Unit
}

@GuestDevice("propulsion:liquid_vector_thruster", bindings = "LiquidVectorEngineBindings")
interface LiquidVectorThruster {
    @GuestCall(binding = "liquidVectorMount")
    fun mount(): ThrusterMount

    @GuestCall(binding = "liquidVectorState")
    fun state(): EngineState

    @Controlled
    @GuestCall(binding = "liquidVectorSetThrottle")
    fun setThrottle(@DoubleRange(min = 0.0, max = 1.0) throttle: Double): Unit

    @Controlled
    @GuestCall(binding = "liquidVectorSetVector")
    fun setVector(
        @DoubleRange(min = -1.0, max = 1.0) x: Double,
        @DoubleRange(min = -1.0, max = 1.0) y: Double,
    ): Unit

    @GuestCall(binding = "liquidVectorClose")
    fun close(): Unit
}

@GuestDevice("propulsion:rcs_thruster", bindings = "RcsEngineBindings")
interface RcsThruster {
    @GuestCall(binding = "rcsMount")
    fun mount(): ThrusterMount

    @GuestCall(binding = "rcsState")
    fun state(): RcsState

    @Controlled
    @GuestCall(binding = "rcsSetThrottle")
    fun setThrottle(@DoubleRange(min = 0.0, max = 1.0) throttle: Double): Unit

    /** Zero-based nozzle index. Single RCS has only nozzle 0. */
    @GuestCall(binding = "rcsNozzle")
    fun nozzle(@IntRange(min = 0, max = 3) index: Int): RcsNozzle

    @Controlled
    @GuestCall(binding = "rcsSetNozzle")
    fun setNozzle(
        @IntRange(min = 0, max = 3) index: Int,
        @DoubleRange(min = 0.0, max = 1.0) throttle: Double,
    ): Unit

    @GuestCall(binding = "rcsClose")
    fun close(): Unit
}
