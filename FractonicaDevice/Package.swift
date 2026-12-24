// swift-tools-version: 6.0
//
// FractonicaDevice: what makes an app a device of a Fractonica network.
//
//   FractonicaNode   the app beside the boards: an address, a name, presence, its battery, and
//                    "identify"
//   FractonicaInstruments
//                    what a phone or a Mac lends its network: its cameras and its microphone,
//                    their switches, what is live, and the app's whole life as a device. The
//                    app Fractonica and the small app Fractonica Device both stand on it.
//
// The node itself is the firmware's own code, compiled for the phone and the Mac: the package at
// the root of the devices repository, a sibling checkout (docs/design/unify-u1-stage3.md there).
// It is a package of its own, beside FractonicaLink, so that an app that only keeps records does
// not compile a firmware.
//
//     swift test            (or Tools/test-node.sh; the tests start a private hub)
//
// The package must not be named FractonicaNode: that is the devices package's name, and SwiftPM
// refuses to resolve the two together when this one is the root (`swift test`).

import PackageDescription

let package = Package(
    name: "FractonicaDevice",
    platforms: [
        .iOS(.v15),
        .macOS(.v14),
    ],
    products: [
        .library(name: "FractonicaNode", targets: ["FractonicaNode"]),
        .library(name: "FractonicaInstruments", targets: ["FractonicaInstruments"]),
    ],
    dependencies: [
        .package(path: "../FractonicaLink"),
        .package(path: "../../devices"),
    ],
    targets: [
        .target(
            name: "FractonicaNode",
            dependencies: [
                .product(name: "FractonicaClient", package: "FractonicaLink"),
                .product(name: "FractonicaEarlier", package: "FractonicaLink"),
                .product(name: "FractonicaNodeCore", package: "devices"),
            ]
        ),
        .target(
            name: "FractonicaInstruments",
            dependencies: [
                "FractonicaNode",
                .product(name: "FractonicaClient", package: "FractonicaLink"),
                .product(name: "FractonicaEarlier", package: "FractonicaLink"),
            ]
        ),
        .testTarget(
            name: "FractonicaNodeTests",
            dependencies: [
                "FractonicaNode",
                .product(name: "FractonicaClient", package: "FractonicaLink"),
                .product(name: "FractonicaRecords", package: "FractonicaLink"),
            ]
        ),
    ]
)
