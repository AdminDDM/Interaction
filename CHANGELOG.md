# Changelog

## 1.2.0

- Added `/interaction permit <action|all> <global|player>` and `/interaction restrict <action|all> <global|player>` on Fabric and Paper servers. Players can manage their own incoming gestures without installing the client mod.
- Set a default for everyone with `global`, or use a Minecraft username to set an exception. Rules are saved on the server and persist across reconnects and restarts.
- Added `/interaction incoming status` to view server-side rules and `/interaction incoming reset` to clear them.
- Server-side permits do not override blocks set in the client's Incoming Actions menu.

Verified on Fabric and Paper for Minecraft 1.20.1, 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3, and 26.4.

## 1.1.1

- Renamed the Purr, Tight Hug, and Declare Love shortcuts to `/purr`, `/huuug`, and `/love` on Fabric and Paper. The `/interaction` action IDs are unchanged.

## 1.1.0

- Added `/interaction <action> <player>` and eight gesture shortcuts on Fabric servers and Paper. Players can use them without installing the client mod.
- Commands use the same effects, cooldowns, range, line-of-sight checks, and incoming rules as the wheel. Existing wheel layouts, server settings, and network channels are unchanged.
- Available for Minecraft 1.20.1, 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3, and 26.4.
