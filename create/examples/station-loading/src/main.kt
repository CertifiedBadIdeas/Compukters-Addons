/*
 * The Compukters Developers
 * Copyright 2026 Vsevolod Petrov (lazyhat)
 * Licensed under the Apache License, Version 2.0.
 */

import compukter.concurrent.Tasks
import create.actuators.Clutch
import create.display.DisplayLink
import create.trains.TrainStation

// Player-supplied names can contain characters that do not fit on a single board line.
fun boardName(name: String): String = buildString {
    for (c in name.take(96)) {
        append(if (c.code < 32 || c.code in 127..159 || c.code in 8232..8233) ' ' else c)
    }
}

fun main(args: Array<String>) {
    require(args.size <= 1) { "Usage: station-loading [cargo-train-uuid]" }
    val cargoId = if (args.size == 0) "" else args[0]
    val station = TrainStation.named("platform")
    val loader = if (cargoId == "") null else Clutch.named("loader")
    var engaged = false
    var lastLine = ""
    var lastId = ""
    try {
        loader?.setConnected(false)
        while (true) {
            val state = station.state()
            val load = state.present && cargoId != "" && state.trainId == cargoId
            if (load != engaged) {
                loader?.setConnected(load)
                engaged = load
            }
            val name = boardName(state.trainName)
            val status = when {
                !state.trackConnected -> "NO TRACK"
                load -> "LOADING " + name
                state.present -> "AT PLATFORM " + name
                state.approaching -> "APPROACHING " + name
                else -> "PLATFORM CLEAR"
            }
            val line = if (state.trackConnected) boardName(state.stationName) + " | " + status else status
            if (line != lastLine || state.trainId != lastId) {
                DisplayLink.setText(line)
                println(line + " " + state.trainId)
                lastLine = line
                lastId = state.trainId
            }
            Tasks.sleepTicks(5)
        }
    } finally {
        loader?.setConnected(false)
    }
}
