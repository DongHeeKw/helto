// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "HeltoContracts",
    platforms: [.iOS(.v15)],
    products: [.library(name: "HeltoContracts", targets: ["HeltoContracts"])],
    targets: [
        .target(name: "HeltoContracts"),
        .testTarget(name: "HeltoContractsTests", dependencies: ["HeltoContracts"])
    ]
)
