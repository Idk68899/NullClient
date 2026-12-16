# NullClient

Fabric client mod targeting Minecraft 26.2.

## AI additions in this update

- **Fastest / Sequential planning modes** in the AI panel and in the standard AI tab.
- **AI-tab route arrow** showing the next node, coordinates, and distance; the Parkour map also draws the active path as cyan arrows.
- **`speedrun <item> [count]`** shortcut: switches the planner to Fastest mode and runs the existing item-goal planner. This is an item-focused route, not an automated full-game/Ender Dragon speedrun.
- **Instant steering and faster movement** options, direct-to-node steering, and a no-progress watchdog that tries a jump before replanning when the player is stuck. Station selection now requires a clear line of sight, so a crafting table or furnace behind a wall cannot steal the AI aim.
- **Parkour freecam** for inspecting loaded terrain, setting checkpoints from the camera position, and viewing checkpoint coordinates and planned route lines. Controls: WASD, Space/Shift, arrow keys to rotate, Sprint to move faster. It stops the AI while enabled and does not move the player.
- Ore scanning continues to use the existing client-side loaded-chunk index. With Vision enabled, only recently seen blocks count; with Vision disabled, the scanner can inspect blocks in chunks already loaded by the client. It does not load remote chunks or bypass server-side visibility.

## Build

The included GitHub Actions workflow builds with Java 25 and Gradle 9.5.1. The local source archive is not a compiled JAR; build it with the repository workflow or an equivalent Java 25 / Gradle 9.5.1 environment.
