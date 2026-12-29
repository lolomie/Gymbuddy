// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "GymCore",
    platforms: [.iOS(.v17), .macOS(.v13)],
    products: [.library(name: "GymCore", targets: ["GymCore"])],
    targets: [
        .target(name: "GymCore", resources: [.process("Resources")]),
        .testTarget(name: "GymCoreTests", dependencies: ["GymCore"])
    ]
)
