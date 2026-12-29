<img align="right" src="src/main/resources/assets/interaction/icon.png" width="64" alt="Interaction mod icon">

# Interaction

Interaction adds a radial menu for social gestures in Minecraft. Look at another player to thank them, shake hands, hug them, and more. Each gesture uses Minecraft's own particles, sounds, and messages rather than character animations.

## Installation

**Interaction 1.2.0** supports the Fabric and Paper Minecraft Java Edition versions below. Use the JAR for your exact game version. [Fabric Loader](https://fabricmc.net/use/installer/) and [Fabric API](https://modrinth.com/mod/fabric-api) are required wherever the Fabric JAR is installed; [Mod Menu](https://modrinth.com/mod/modmenu) is optional.

| Minecraft | Java | Tested Fabric Loader | Tested Fabric API | Tested Paper build | Sources |
| --- | --- | --- | --- | --- | --- |
| 26.4.1 | 25 | 0.20.1 | 0.170.1+26.4.1 | 90 (beta) | [Port](ports/26.4.1/) |
| 26.4 | 25 | 0.20.1 | 0.169.3+26.4 | 67 (alpha) | [Port](ports/26.4/) |
| 26.3 | 25 | 0.20.1 | 0.169.0+26.3 | 277 | [Port](ports/26.3/) |
| 26.2 | 25 | 0.20.1 | 0.161.1+26.2 | 135 | [Port](ports/26.2/) |
| 26.1.2 | 25 | 0.19.3 | 0.155.2+26.1.2 | 74 | [Fabric](src/), [Paper](paper/) |
| 1.21.11 | 21 | 0.19.3 | 0.141.7+1.21.11 | 133 | [Port](ports/1.21.11/) |
| 1.21.1 | 21 | 0.19.3 | 0.116.12+1.21.1 | 133 | [Port](ports/1.21.1/) |
| 1.20.1 | 17+ (tested on 21) | 0.19.3 | 0.92.13+1.20.1 | 196 | [Port](ports/1.20.1/) |

The Paper 26.4.1 plugin was tested on build 90 beta; Paper 26.4 was tested on build 67 alpha. Try it on a test server before deploying it to production. See [port verification and build instructions](ports/README.md).

- **Client:** Put the Interaction JAR and Fabric API in your client's `mods` folder. This is all you need for the wheel and local effects.
- **Fabric server (optional):** Put the same Interaction JAR and Fabric API in the server's `mods` folder.
- **Paper server (optional):** Put the separate Interaction Paper plugin JAR for your Minecraft version in the server's `plugins` folder. It does not require Fabric or Fabric API. The client mod is optional for server commands.
- **Folia server:** Install the single Interaction 1.2.1 Folia JAR in the server's `plugins` folder. Choose a matching Fabric client build if you want the wheel; vanilla commands need no mod.

### Folia compatibility (1.2.1)

| Minecraft | Java |
| --- | --- |
| 1.20.1, 1.20.2, 1.20.4 | 17 |
| 1.20.6, 1.21.4, 1.21.5, 1.21.6, 1.21.8, 1.21.11 | 21 |
| 26.1.2, 26.2, 26.3 | 25 |

The same server JAR runs on these listed Folia releases. Gestures are validated on the participants' owning region; player effects are sent on each viewer's entity scheduler. If a target is in a different independently ticking region, a gesture is unavailable until both players are in the same safely owned region. Player name suggestions for incoming rules are limited to visible, locally owned players on Folia; typing any valid Minecraft username still works. See the [Folia test report](docs/qa/folia-1.2.1.md). No official Folia builds exist for 26.4 or 26.4.1.


On both server types, players without the client mod can send gestures with commands and receive their effects. The client mod is required for the wheel and personal rules.

## Server commands

Starting in **1.1.0** for Fabric/Paper (1.2.1 for Folia), any player can use `/interaction <action> <player>` on a server with Interaction. Use the player's Minecraft username, not a display nickname or selector. No client mod is needed. The wheel and commands share the same cooldown, server settings, distance and line-of-sight checks, and the recipient's synced rules.

| Action | Action ID | Shortcut |
| --- | --- | --- |
| Thank | `thank` | `/thank <player>` |
| Purr | `purr` | `/purr <player>` |
| Handshake | `handshake` | `/handshake <player>` |
| Hug | `hug` | `/hug <player>` |
| Tight hug | `tight_hug` | `/huuug <player>` |
| Kiss | `kiss` | `/kiss <player>` |
| Passionate kiss | `passionate_kiss` | `/kiiiss <player>` |
| Declare love | `love` | `/love <player>` |

In **1.1.1**, `/purr`, `/huuug`, and `/love` replace the previous shortcuts. The action IDs for `/interaction` are unchanged.

If another mod or plugin owns a shortcut, use the full command, for example `/interaction tight_hug Alex`. Paper also provides the namespaced form `/interaction:interaction tight_hug Alex`.

## Using the wheel

1. Aim at another player and hold **Left Alt**. Their name appears above the wheel.
2. Hover an action and release the key, or **left-click** its sector, to use it.
3. Press **Esc**, or release the key in the center or outside the wheel, to close it without acting. **Left-click the center gear** to edit the wheel for that player.

Rebind **Interaction Wheel** under **Options → Controls → Key Binds → Interaction**. Gestures are for players, not mobs. The target must be within range and in line of sight; spectators cannot send or receive gestures. The default range is **3 blocks**.

<img src="docs/media/dark-wheel.jpg" width="760" alt="The dark action wheel with eight colored icons and Kiss highlighted">

## Actions

A new profile starts with all eight actions in this order. The picker uses the same order. Successful actions show a colored symbol and separator followed by white chat text, plus a matching action bar. **Passionate kiss** and **Declare love** also show a large title.

| Action | Particles | Sound | Default cooldown |
| --- | --- | --- | ---: |
| Thank | Critical-hit particles | None | 10 s |
| Purr | Critical-hit particles | Cat purr | 10 s |
| Handshake | Critical-hit particles | Turtle shell equip | 10 s |
| Hug | Critical-hit particles | Leather armor equip | 10 s |
| Tight hug | Hearts around the sender; critical-hit particles around both | Leather armor equip | 10 s |
| Kiss | Hearts | Dolphin eating | 10 s |
| Passionate kiss | Larger burst of hearts | Dolphin eating | 10 s |
| Declare love | Largest burst of hearts | Dolphin eating and leather armor equip | 30 s |

![Interaction demo: xenox uses all eight actions on _OLINT_](docs/media/all-actions.gif)

Cooldowns are separate for each sender and action. The action bar tells you how long to wait if you try again too soon.

## Customize your wheel

Open **Interaction → Configure** in Mod Menu, or assign **Default Interaction Wheel Settings** under Key Binds. The settings shortcut has no key assigned by default.

- **Default wheel:** Sets the layout for players who don't have a custom layout.
- **Per-player wheel:** Open the wheel while aiming at that player, then click the center gear. Your first edit makes a separate copy of the default layout. Click **Use default wheel** to remove that override.
- **Eight editable slots:** Click a slot to assign any action or choose **Empty** to remove it. **Back** returns without changing the slot. The in-game wheel hides empty slots and spreads the remaining actions evenly around the circle in the same clockwise order.
- **Two themes:** **Dark** is the default, with dark sectors and colored icons. Switch to **Colorful** in the default wheel settings for colored sectors. The theme applies to the action wheel and both types of settings wheel.

Layouts and theme are saved locally in `config/interaction-wheel.json`. Per-player layouts use case-insensitive usernames, so the same name uses the same layout on any server you join from that Minecraft installation.

![Wheel customization demo: clearing two slots leaves six evenly spaced actions](docs/media/wheel-customization.gif)

## Choose what others can do to you

In the default or per-player wheel editor, click the center **Incoming actions** button. This separate wheel always lists all eight gestures, even if you don't use them on your own action wheel.

- **Everyone:** Click an action to switch it between **Allowed** and **Blocked**. All eight are allowed initially.
- **One player:** In that player's editor, each click cycles **Use default → Allowed → Blocked**. An explicit choice overrides your rule for everyone. For example, you can block kisses from everyone and allow them from a specific player. The badges show inherited (`=`), explicitly allowed (`+`), or explicitly blocked (`×`). Up to 512 player exceptions can be saved.
- Click the center gear to go back to the editor. If a gesture is blocked, the server tells only its sender and does not start a cooldown. A personal exception cannot enable a gesture that the server has disabled.

![Incoming actions wheel showing which gestures everyone is allowed or blocked from using](docs/media/incoming-rules.jpg)

### Manage incoming gestures without the client mod

On a server running Interaction 1.2.0+ for Fabric/Paper or 1.2.1+ for Folia, anyone can control **their own** incoming gestures:

- `/interaction restrict kiss global` prevents everyone from sending you kisses unless you have an explicit player exception.
- `/interaction permit kiss Steve` allows that gesture from Steve on this server.
- `/interaction restrict all Steve` blocks all eight gestures from Steve.
- `/interaction incoming status [player]` shows your server-side rules. `/interaction incoming reset kiss Steve` removes one exception; `/interaction incoming reset` clears all your server-side rules.

Use an action ID from the commands table or `all`. In the last argument, `global` sets your default for other players, not a rule for the whole server. Use `player:Global` if a player's actual username is Global. Server command settings persist after reconnect and server restart. If you also use the client settings wheel, **either** set of rules can block a gesture; a server-side permit never bypasses a client-side block.

### Client settings wheel

Your rules are saved locally in `config/interaction-incoming.json` and follow usernames across servers. Your client sends its rules when you join a compatible server and whenever you change them. The server keeps them in memory only while you're connected and checks them before playing the effects. If you connect without the client mod, your previously set rules don't apply. Server-side rule files from older versions are not read or modified. A server without Interaction cannot enforce these rules; the settings screen shows a warning.

## Multiplayer behavior

| Setup | What happens when you use a gesture |
| --- | --- |
| **Client only** | Only you see the particles and messages and hear the sound. No gesture request is sent to the server, and the other player gets no notification. |
| **Fabric mod or Paper/Folia plugin on the server** | Both participants get their own chat message and on-screen effects, even if the recipient uses a vanilla client. Nearby players can see particles and hear most sounds. Purr audio is sent only to the two participants, and Thank is silent. |

Interaction uses each player's Minecraft language, including for chat messages sent to players without the mod. If a translation isn't available for a language or an individual message, Interaction uses English.

## Server configuration

Both server implementations use the same action IDs, options, and defaults. Edit the entries under `gestures` and restart the server to apply the changes.

### Fabric: `config/interaction-server.json`

```json
{
  "gestures": {
    "hug": { "enabled": true, "cooldownSeconds": 10, "maxDistance": 3.0 },
    "passionate_kiss": { "enabled": false },
    "love": { "enabled": true, "cooldownSeconds": 30, "maxDistance": 3.0 }
  }
}
```

### Paper/Folia: `plugins/Interaction/config.yml`

```yaml
gestures:
  hug:
    enabled: true
    cooldownSeconds: 10
    maxDistance: 3.0
  passionate_kiss:
    enabled: false
  love:
    enabled: true
    cooldownSeconds: 30
    maxDistance: 3.0
```

- **`enabled`:** Defaults to `true`. Disabled actions are removed from the live wheel on that server without changing saved layouts.
- **`cooldownSeconds`:** Accepts 0–3,600 seconds; `0` turns off that action's cooldown. Paper/Folia still limits incoming action attempts to one every 100 ms per sender.
- **`maxDistance`:** Distance in blocks, from 0.1 to 64. Defaults to `3.0`.
- **Action IDs:** `thank`, `purr`, `handshake`, `hug`, `tight_hug`, `kiss`, `passionate_kiss`, `love`. Omitted actions or fields use their defaults.

## Build from source

With Java 25, run `./gradlew build` for the 26.1.2 Fabric mod or `./gradlew -p paper build` for the 26.1.2 Paper plugin. For another version, see the [port build commands](ports/README.md). Build the Java 17 Folia universal server JAR with `folia/build.sh /path/to/expanded-folia-1.20.1` using an available JDK. See [Folia QA reproduction](folia/qa/README.md).

## Languages

Interaction includes 19 locale files: Arabic (Saudi Arabia), Chinese (Simplified), English (US), French, German, Japanese, Polish, Portuguese (Brazil), Romanian, Russian, Spanish (Argentina, Chile, Ecuador, Mexico, Spain, Uruguay, and Venezuela), Turkish, and Ukrainian.

## License

[All Rights Reserved](LICENSE). You may install and run official releases of the Fabric mod and Paper/Folia plugin.

By **rolano**.
