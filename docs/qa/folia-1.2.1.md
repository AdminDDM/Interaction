# Interaction 1.2.1 — Folia verification

**2,074/2,074 real dedicated-server assertions** across 17 official builds: 12 Folia (1,464/1,464) and five Paper (610/610). Each run includes two real server boots, five real TCP protocol clients, independent groups of two players, a nearby vanilla client, and a complete restart with saved incoming rules. On Folia the helper verifies that the two groups are ticked by distinct region owners. No production save or external server was modified.

| Platform | Minecraft | Official build/channel | Java | Assertions |
| --- | --- | --- | --- | --- |
| Folia | 1.20.1 | 17 (ALPHA) | 17 | 122/122 |
| Folia | 1.20.2 | 20 (ALPHA) | 17 | 122/122 |
| Folia | 1.20.4 | 31 (ALPHA) | 17 | 122/122 |
| Folia | 1.20.6 | 6 (ALPHA) | 21 | 122/122 |
| Folia | 1.21.4 | 6 (ALPHA) | 21 | 122/122 |
| Folia | 1.21.5 | 12 (ALPHA) | 21 | 122/122 |
| Folia | 1.21.6 | 6 (STABLE) | 21 | 122/122 |
| Folia | 1.21.8 | 6 (STABLE) | 21 | 122/122 |
| Folia | 1.21.11 | 14 (STABLE) | 21 | 122/122 |
| Folia | 26.1.2 | 8 (STABLE) | 25 | 122/122 |
| Folia | 26.2 | 7 (BETA) | 25 | 122/122 |
| Folia | 26.3 | 31 (STABLE) | 25 | 122/122 |
| Paper | 1.20.1 | 196 (STABLE) | 17 | 122/122 |
| Paper | 1.21.4 | 232 (STABLE) | 21 | 122/122 |
| Paper | 1.21.11 | 133 (STABLE) | 21 | 122/122 |
| Paper | 26.1.2 | 74 (STABLE) | 25 | 122/122 |
| Paper | 26.4.1 | 94 (BETA) | 25 | 122/122 |

## Exact tested JAR

- `interaction-folia-1.2.1-universal.jar`
- 57,613 bytes
- SHA-256 `0113d55ab1b44d7455beccbf46b76ab9910bb22a4899a5c46cbbbf2732dc274b`
- Java 17 class target, including on modern servers (run each server on its own required Java runtime).
- Source: `folia/`; no test helper classes are included in the release JAR.

The same binary hash was verified in every test server's plugin directory. The old Fabric and Paper/Purpur binaries remain unchanged.

## Functional coverage

The test sends real Minecraft command packets and real Interaction custom payloads. The eight gestures are executed simultaneously in two groups on separate regions, with one group using the wheel protocol and the other using slash commands for each action. Assertions cover the client ready/channel rule handshake and exact configured default distance; outgoing/incoming localized translation keys; particles received by a nearby vanilla viewer; sound and title packets; no gesture chat leakage to the distant group; per-action cooldown and persistence across reconnect; personal global and player exception rules; client incoming block and exception masks; rejection of a malformed rule update without discarding the last valid consent; foreign region rejection, actual out-of-range players, hidden targets, obstructed line of sight, spectator target, mounted target, vanilla sender, and movement into another region. Rules are tested again after target reconnect and a full server restart, including reset and a subsequent allowed gesture. Each server is checked for clean shutdown and region-ownership/plugin exceptions.

The QA also runs the existing incoming rules regression on Java 17, including corrupt files and tab completion, and a separate concurrent storage test: 64 independent player UUIDs × 10 cycles × 8 assertions = **5,120/5,120**, with simultaneous writes, cache eviction and reread. These are unit/storage checks and are not included in the 2,074 real-server total.

## Scope and limitations

There is no official Folia 26.4 or 26.4.1 release. Paper 26.4.1 was tested separately, not claimed as Folia. The newly built server JAR uses the same wheel protocol, but a matching public Fabric client mod is only available for the previously published Minecraft versions. The newly added Folia-only game versions can use vanilla commands without a matching Fabric build.

Tests are protocol-level on real offline-mode servers; a graphical Fabric client and online-mode authentication were not exercised in this port. No external protection/vanish implementations other than the test helper's actual Bukkit hide/show API, no third-party plugin interop or high-population performance benchmark was performed.

Folia verifies participant ownership and line-of-sight chunks before accessing them. A target currently in another independently owned region is unavailable until both participants are safely local. Remote player names are deliberately omitted from Folia rule tab completion when ownership prevents a safe visibility read; typing a valid username still works. Effects on nearby viewers are evaluated and sent on each viewer's entity scheduler. No cross-region world or entity access is used for gesture handling.

## Reproduction and evidence

- [QA instructions and source](../../folia/qa/README.md)
- [Individual test transcripts](../../folia/qa/test-results/)
- [Hashes and server builds](../../folia/qa/tested-builds.json)
