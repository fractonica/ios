import FractonicaInstruments

extension LiveSource {
    /// Which cameras and microphone a launch uses (`--live`). One that pins
    /// anything never uses the real ones, whatever it asks for.
    init(_ arguments: LaunchArguments, fleet: FleetSource) {
        switch arguments.live {
        case "made": self = .made
        case "shown": self = .shown
        default: self = fleet == .live && !arguments.pinsState ? .device : .demo
        }
    }
}
