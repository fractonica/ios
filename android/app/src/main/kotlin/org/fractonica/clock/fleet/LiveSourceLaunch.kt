package org.fractonica.clock.fleet

import org.fractonica.clock.model.LaunchArguments
import org.fractonica.instruments.LiveSource

/** Which cameras and microphone a launch uses (`--live`). One that pins anything never uses the real ones, whatever it asks for. */
fun liveSource(arguments: LaunchArguments, fleet: FleetSource): LiveSource = when {
    arguments.live == "made" -> LiveSource.Made
    arguments.live == "shown" -> LiveSource.Shown
    fleet == FleetSource.Live && !arguments.pinsState -> LiveSource.Device
    else -> LiveSource.Demo
}
