# Interaction ports

The repository root targets Minecraft **26.1.2**. Each directory below `ports/` is a separate Gradle project for one Minecraft version, with the universal Fabric mod under `src/` and the Paper plugin under `paper/`.

## Building

Run the shared Gradle wrapper from the repository root. Replace `26.4.1` with the exact Minecraft version you want:

```sh
./gradlew -p ports/26.4.1 build
./gradlew -p ports/26.4.1/paper build
```

On Windows, use `gradlew.bat` instead. Use Java 25 for 26.x or Java 21 for 1.21.x. For 1.20.1, run Gradle with Java 21 and make the Java 17 compilation toolchain available. Fabric builds are universal: the same mod JAR runs on a client or dedicated Fabric server.

See the [main README](../README.md#installation) for the tested Fabric Loader, Fabric API, and Paper build for each version.

## Baseline verification (1.0.2)

| Minecraft | Fabric client and server | Paper bridge |
| --- | --- | --- |
| 26.2 | Live two-client test with the radial wheel: denial, exception, successful gesture and cooldown | Live two-client test: denial, exception, successful gesture and cooldown |
| 26.3 | Live two-client test: denial, exception, successful gesture and cooldown | Live two-client test: denial, exception, successful gesture and cooldown |
| 26.4 | Live two-client test: denial, exception, successful gesture and cooldown; settings wheel visually checked | Live two-client test: denial, exception, successful gesture and cooldown |
| 1.21.11 | Live two-client test with the radial wheel: denial, exception, successful gesture and cooldown | Live server protocol test: permissions, exception, localization, cooldown and particles |
| 1.21.1 | Live two-client test including real radial selection, gestures, effects, cooldown and distance | Live two-client test including gestures, permissions, distance, sounds and titles |
| 1.20.1 | Live protocol plus graphical client test: wheel, rules, effects and reconnect | Live server protocol test: rules, localization, cooldown, distance, line of sight and reconnect |

Baseline verification is functional; these builds were not load-tested at high concurrency. See the [1.1.0 changelog](../CHANGELOG.md) for the server commands added in this update.

[SHA-256 checksums](SHA256SUMS.txt) identify the twelve 1.0.2 port JARs. Paths are relative to the builds archive; binaries are not stored in these source directories.

## 26.4.1 compatibility port (1.2.0)

See [26.4.1 verification](26.4.1/QA.md) for the exact builds and tests. The 26.4 source and binaries remain unchanged.
