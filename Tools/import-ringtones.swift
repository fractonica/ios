#!/usr/bin/env swift
// Makes the sounds the seven ζ of a Nuclide ring with (App/Alarms, `RingTone`), and those a story bears as its node
// passes (App/Stories, `NodeChime`), from WAV files of your own:
//
//     swift Tools/import-ringtones.swift <the game's `sound` folder>             (from any directory)
//
// They are the owner's choice (2026-12-22), sounds of a game, and not ours to pass on: what is written here,
// App/Resources/Rings/imported/ring-<name>.caf and mark-<name>.caf, is in .gitignore and stays on this machine and in
// the apps built on it. An app built without them uses the sounds of Tools/make-ringtones.swift.
//
// The first Fractonica app's way (its scripts/import-sounds.swift): each is mixed to mono, repeated whole while it fits
// in 28 s (the system plays no notification's or alarm's sound of 30 s or more), so that the file goes round as the
// sound does, brought to a peak of 0.9, and written as IMA4 in a CAF (afconvert). A story's are taken once, from the
// first thing to be heard in them on, at the 48 kHz of a story.
import AVFoundation
import Foundation

guard CommandLine.arguments.count == 2 else {
    FileHandle.standardError.write(Data("usage: swift Tools/import-ringtones.swift <the game's sound folder>\n".utf8))
    exit(2)
}
let source = URL(fileURLWithPath: (CommandLine.arguments[1] as NSString).expandingTildeInPath)
let scriptURL = URL(fileURLWithPath: CommandLine.arguments[0]).standardizedFileURL
let out = scriptURL.deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("App/Resources/Rings/imported")

/// The files, in the owner's order, and `RingTone`'s case for each.
let sounds: [(file: String, name: String)] = [
    ("scanner_alert_pass1", "scanner"), ("razortrain_horn1", "razorTrain"), ("manhack_alert_pass1", "manhack"),
    ("combine_bank_alarm_loop4", "bank"), ("city_siren_loop2", "citySiren"), ("apc_alarm_pass1", "apc"),
    ("alarm_citizen_loop1", "citizen"), ("alarm1", "alarm"), ("siren", "siren"), ("klaxon1", "klaxon"), ("train_horn2", "trainHorn"),
]
/// A story's, at a Helion's node and at a longer period's: the first Fractonica app's two.
let marks: [(file: String, name: String)] = [("common/bugreporter_succeeded", "rare"), ("items/battery_pickup", "epic")]
let all = sounds.map { (file: "ambient/alarms/\($0.file)", name: "ring-\($0.name)", rings: true) }
    + marks.map { (file: $0.file, name: "mark-\($0.name)", rings: false) }
let longest = 28.0

func fail(_ why: String) -> Never {
    FileHandle.standardError.write(Data((why + "\n").utf8))
    exit(1)
}

/// A file's samples, its channels mixed, and its rate.
func read(_ url: URL) throws -> (samples: [Float], rate: Double) {
    let file = try AVAudioFile(forReading: url), format = file.processingFormat
    guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(file.length)) else { fail("no room for \(url.path)") }
    try file.read(into: buffer)
    let channels = Int(format.channelCount), count = Int(buffer.frameLength)
    guard let data = buffer.floatChannelData, count > 0 else { fail("nothing to hear in \(url.path)") }
    let mono = (0 ..< count).map { at in (0 ..< channels).reduce(Float(0)) { $0 + data[$1][at] } / Float(channels) }
    return (mono, format.sampleRate)
}

let missing = all.map { source.appendingPathComponent("\($0.file).wav") }.filter { !FileManager.default.fileExists(atPath: $0.path) }
if !missing.isEmpty { fail("not there:\n" + missing.map(\.path).joined(separator: "\n")) }
let work = FileManager.default.temporaryDirectory.appendingPathComponent("rings-\(UUID().uuidString)")
try FileManager.default.createDirectory(at: work, withIntermediateDirectories: true)
defer { try? FileManager.default.removeItem(at: work) }
try FileManager.default.createDirectory(at: out, withIntermediateDirectories: true)

for (file, name, rings) in all {
    var (sound, rate) = try read(source.appendingPathComponent("\(file).wav"))
    if !rings, let loudest = sound.map(abs).max(), let first = sound.firstIndex(where: { abs($0) > loudest / 40 }) { sound.removeFirst(first) }
    let times = rings ? Int(longest * rate) / sound.count : 1
    guard times > 0 else { fail("\(file) is longer than \(Int(longest)) s") }
    let peak = max(sound.map(abs).max() ?? 1, 1e-6)
    let samples = [[Float]](repeating: sound.map { $0 * 0.9 / peak }, count: times).joined()
    // A 16-bit WAV for afconvert.
    let raw = work.appendingPathComponent("\(name).wav"), target = out.appendingPathComponent("\(name).caf")
    do {
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: rate, AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false,
        ]
        let written = try AVAudioFile(forWriting: raw, settings: settings)
        guard let buffer = AVAudioPCMBuffer(pcmFormat: written.processingFormat, frameCapacity: AVAudioFrameCount(samples.count)) else { fail("no room") }
        for (at, sample) in samples.enumerated() { buffer.floatChannelData?[0][at] = sample }
        buffer.frameLength = AVAudioFrameCount(samples.count)
        try written.write(from: buffer)
    }
    let convert = Process()
    convert.executableURL = URL(fileURLWithPath: "/usr/bin/afconvert")
    convert.arguments = ["-f", "caff", "-d", rings ? "ima4" : "ima4@48000", "-c", "1", "-r", "127", raw.path, target.path]
    try convert.run()
    convert.waitUntilExit()
    guard convert.terminationStatus == 0 else { fail("afconvert could not write \(target.lastPathComponent)") }
    print(String(format: "%@  %d x %.2f s = %.2f s", target.lastPathComponent as NSString, times, Double(sound.count) / rate, Double(samples.count) / rate))
}
