# Interaction 1.2.0 — Minecraft 26.4.1

Compatibility port of the 26.4 source; no gesture IDs, art, gameplay, network format or rule behavior changed.

- Java 25.0.5.1 (Temurin), Fabric Loader 0.20.1, Fabric API 0.170.1+26.4.1, optional Mod Menu 22.0.0-rc.1.
- Paper 26.4.1 build 90 beta (2f41c8a), API `26.4.1.build.90-beta`. Test experimental Paper versions before production.
- Actual dedicated Fabric and Paper servers each accepted two real local protocol clients. Offline loopback only; not a high-concurrency or authentication test.
- 39 passing assertions per server, 78 in total: all eight gestures and their received messages, particle and sound packets (Thank silent), titles for Love and Passionate Kiss, per-action cooldown, distance gate, server commands restricting and permitting, recipient-only silence on denial, per-player exception, status/reset, synced client denial, real wheel request payload, reconnect persistence.
- Genuine official Minecraft 26.4.1 graphical Fabric client with the released mod, Fabric API and optional Mod Menu, connected separately to both servers. Radial wheel opened on both; on Paper, hovering Purr and releasing Left Alt sent a successful real gesture to the second player, and the per-player wheel editor and incoming-actions wheel opened with legible icons and labels. Actual screenshots inspected; packets verified. Software Vulkan (Mesa llvmpipe), null audio output, no music/sound assets downloaded.

## Build artifacts

Direct Java 25 compilation against the official Minecraft 26.4.1 client + Fabric API and Loader and the Paper 26.4.1 build 90 bundled API/libraries. Both actual JARs were tested. Gradle project metadata was updated; Gradle dependency resolution was blocked by the build environment's JVM network access, so the verified binary build used javac/jar instead.

SHA-256:
- `interaction-mc26.4.1-fabric-1.2.0.jar`: `b494992b79134786d84e675785dac4f2ca090703864bb2576aa01970a3b6e504`.
- `interaction-paper-mc26.4.1-1.2.0.jar`: `27b07c91dc235b757d3d409993ad1bc5095e5123ad88504b02450631c0cd4b7f`.
