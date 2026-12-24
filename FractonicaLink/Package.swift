// swift-tools-version: 6.0
//
// FractonicaLink: what makes an app a part of a Fractonica network.
//
//   FractonicaRecords   records as a hub keeps them: the types, JSON, the canonical form and its
//                       hash, the last-writer rule, and a store (SQLite and a folder of files)
//   FractonicaClient    a hub's client port: pairing, the API, the token's vault, the sync engine,
//                       finding hubs on the network
//
// The contract both implement is in the devices repository: docs/spec/12-records.md and
// 13-clients.md (API version 1). The device role and the hub role come as two more modules
// (design unify-u1, stages 3 and 5).
//
//     swift test            (or Tools/test.sh; the client's tests start a private hub, see README.md)
//
// No third-party package. FractonicaKit (the clock) is not a dependency: an app that shows
// Fractonica time links both.

import PackageDescription

let package = Package(
    name: "FractonicaLink",
    platforms: [
        .iOS(.v15),
        .macOS(.v14),
    ],
    products: [
        .library(name: "FractonicaRecords", targets: ["FractonicaRecords"]),
        .library(name: "FractonicaClient", targets: ["FractonicaClient"]),
        .library(name: "FractonicaEarlier", targets: ["FractonicaEarlier"]),
    ],
    targets: [
        .target(name: "FractonicaRecords"),
        .target(name: "FractonicaEarlier"),
        .target(name: "FractonicaClient", dependencies: ["FractonicaRecords", "FractonicaEarlier"]),
        .testTarget(name: "FractonicaRecordsTests", dependencies: ["FractonicaRecords"]),
        .testTarget(name: "FractonicaClientTests", dependencies: ["FractonicaClient", "FractonicaRecords"]),
    ]
)
