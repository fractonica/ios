import Foundation
import FractonicaNodeCore
#if os(iOS)
import UIKit
#elseif os(macOS)
import IOKit.ps
#endif

/// What a device says of its battery.
public struct NodeBattery: Sendable, Hashable {
    public enum Charger: Sendable, Hashable {
        case unknown, unplugged, charging, charged

        var raw: fr_node_charger {
            switch self {
            case .unknown: return FR_NODE_CHARGER_UNKNOWN
            case .unplugged: return FR_NODE_CHARGER_UNPLUGGED
            case .charging: return FR_NODE_CHARGER_CHARGING
            case .charged: return FR_NODE_CHARGER_CHARGED
            }
        }
    }

    /// 0 to 100.
    public let percent: UInt8
    public let charger: Charger

    public init(percent: Int, charger: Charger) {
        self.percent = UInt8(min(100, max(0, percent)))
        self.charger = charger
    }
}

/// The battery of the phone or the Mac this runs on.
@MainActor
public enum SystemBattery {
    /// The battery now; `nil` where there is none (a desktop Mac, a simulator).
    public static var now: NodeBattery? {
        #if os(iOS)
        let device = UIDevice.current
        device.isBatteryMonitoringEnabled = true
        guard device.batteryLevel >= 0 else { return nil }
        let charger: NodeBattery.Charger
        switch device.batteryState {
        case .unplugged: charger = .unplugged
        case .charging: charger = .charging
        case .full: charger = .charged
        default: charger = .unknown
        }
        return NodeBattery(percent: Int((device.batteryLevel * 100).rounded()), charger: charger)
        #elseif os(macOS)
        guard let info = IOPSCopyPowerSourcesInfo()?.takeRetainedValue(),
              let sources = IOPSCopyPowerSourcesList(info)?.takeRetainedValue() as? [CFTypeRef] else { return nil }
        for source in sources {
            guard let facts = IOPSGetPowerSourceDescription(info, source)?.takeUnretainedValue() as? [String: Any],
                  facts[kIOPSTypeKey] as? String == kIOPSInternalBatteryType,
                  let level = facts[kIOPSCurrentCapacityKey] as? Int, let full = facts[kIOPSMaxCapacityKey] as? Int, full > 0 else { continue }
            let charger: NodeBattery.Charger
            if facts[kIOPSPowerSourceStateKey] as? String != kIOPSACPowerValue {
                charger = .unplugged
            } else {
                charger = facts[kIOPSIsChargedKey] as? Bool == true ? .charged : facts[kIOPSIsChargingKey] as? Bool == true ? .charging : .unknown
            }
            return NodeBattery(percent: level * 100 / full, charger: charger)
        }
        return nil
        #else
        return nil
        #endif
    }

    /// The battery whenever the system says that it changed, until the stream is let go.
    public static func changes() -> AsyncStream<NodeBattery> {
        AsyncStream(bufferingPolicy: .bufferingNewest(1)) { continuation in
            #if os(iOS)
            let names = [UIDevice.batteryLevelDidChangeNotification, UIDevice.batteryStateDidChangeNotification]
            let watching = names.map { name in
                Task { @MainActor in
                    for await _ in NotificationCenter.default.notifications(named: name).map({ _ in () }) {
                        if let now { continuation.yield(now) }
                    }
                }
            }
            continuation.onTermination = { _ in watching.forEach { $0.cancel() } }
            #elseif os(macOS)
            let relay = PowerRelay { if let now { continuation.yield(now) } }
            continuation.onTermination = { _ in Task { @MainActor in relay.end() } }
            #else
            continuation.finish()
            #endif
        }
    }
}

#if os(macOS)
/// The Mac's word that a power source changed, on the main run loop.
@MainActor
private final class PowerRelay {
    private let changed: @MainActor () -> Void
    private var source: CFRunLoopSource?

    init(_ changed: @escaping @MainActor () -> Void) {
        self.changed = changed
        let context = Unmanaged.passUnretained(self).toOpaque()
        source = IOPSNotificationCreateRunLoopSource({ context in
            guard let context else { return }
            let relay = Unmanaged<PowerRelay>.fromOpaque(context).takeUnretainedValue()
            MainActor.assumeIsolated { relay.changed() }
        }, context)?.takeRetainedValue()
        if let source { CFRunLoopAddSource(CFRunLoopGetMain(), source, .defaultMode) }
    }

    /// The stream's end holds the relay until this ran.
    func end() {
        if let source { CFRunLoopRemoveSource(CFRunLoopGetMain(), source, .defaultMode) }
        source = nil
    }
}
#endif
