/*
 * The Compukters Developers
 * Copyright 2026 Vsevolod Petrov (lazyhat)
 * Licensed under the Apache License, Version 2.0.
 */

package create.trains

import ru.lazyhat.compukters.api.contracts.GuestCall
import ru.lazyhat.compukters.api.contracts.GuestDevice

/** One server-tick observation. Train fields are empty when neither approaching nor present. */
value class TrainStationState(
    val gameTick: Long,
    val trackConnected: Boolean,
    val stationName: String,
    val approaching: Boolean,
    val present: Boolean,
    val trainId: String,
    val trainName: String,
)

@GuestDevice("create:train_station")
interface TrainStation {
    @GuestCall
    fun state(): TrainStationState
}
