# Merged build: AUTISM Client + NullClient

One mod, two feature sets, separate packages (`autismclient.*` and `dev.nullclient.*`).

- **Build:** this is Autism's Gradle project (its generators, jar-in-jar libs and lite-jar tasks are untouched). NullClient's sources, resources, mixin config and Dear ImGui dependencies were added to it. `./gradlew build`.
- **Menus:** Autism keeps Right Shift. NullClient's menu moved to **Right Ctrl** and has an **AI** button on the main menu (top right, under the Autism buttons) and on the pause menu (top left), so touch launchers can open it without a keyboard.
- **Overlap:** both sides have SafeWalk, Scaffold, KillAura, AutoTotem, AutoArmor, Trajectories and so on. They are independent; use Autism's (richer) or NullClient's (Modules page), not both at once.
- **Docs:** `NULLCLIENT.md` is the NullClient readme (pathfinding, builder, schematics, parkour, speedrun).
- Not compiled here (no Minecraft jars/network in the sandbox). The most likely first-build problems are listed in `NULLCLIENT.md`.
