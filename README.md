# NullClient

Fabric client mod targeting Minecraft 26.2.

## AI additions in this update

- **Fastest / Sequential planning modes** in the AI panel and in the standard AI tab.
- **HUD navigation arrow** showing the current route target and horizontal distance.
- **`speedrun <item> [count]`** shortcut: switches the planner to Fastest mode and runs the existing item-goal planner. This is an item-focused route, not an automated full-game/Ender Dragon speedrun.
- Ore scanning continues to use the existing client-side loaded-chunk index. With Vision enabled, only recently seen blocks count; with Vision disabled, the scanner can inspect blocks in chunks already loaded by the client. It does not load remote chunks or bypass server-side visibility.

## Build

The included GitHub Actions workflow builds with Java 25 and Gradle 9.5.1. The local source archive is not a compiled JAR; build it with the repository workflow or an equivalent Java 25 / Gradle 9.5.1 environment.
