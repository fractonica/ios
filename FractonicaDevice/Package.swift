// swift-tools-version: 6.0
//
// FractonicaDevice: what makes an app a device of a Fractonica network.
//
//   FractonicaNode   the app beside the boards: an address, a name, presence, its battery, and
//                    "identify"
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
        .iOS(.v17),
        .macOS(.v14),
    ],
    products: [
        .library(name: "FractonicaNode", targets: ["FractonicaNode"]),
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
                .product(name: "FractonicaNodeCore", package: "devices"),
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
