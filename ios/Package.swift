// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "AirCore",
    targets: [
        .target(name: "AirCore", path: "Core"),
        .testTarget(name: "AirCoreTests", dependencies: ["AirCore"], path: "Tests")
    ]
)
