# NullClient

Fabric client mod targeting Minecraft 26.2.

## What changed in this pass

### Pathfinding
- **Stuck-while-digging bug fixed.** The follower counted "not moving" while the AI stood still breaking a block or placing a pillar, then failed the route after ~16 ticks. Stalls are now only counted when the AI was actually trying to move.
- **Failed cells are soft penalties, not walls.** The old avoid set boxed the failed cell plus its four neighbours in as solid, which could cut off the only way to the goal (or the start) and force needless tunnelling. Failures now just make those cells more expensive.
- **Slabs, farmland, paths, soul sand, carpets, snow layers** are standable. Standing on a slab used to give the planner no valid start cell. The start cell is corrected for floors a few pixels below full height.
- **Ladders and vines**: new CLIMB moves, followed by the AI.
- **Parkour**: landing columns are checked for clearance (no more jumps into a wall below the landing), long jumps need headroom, the AI lines up on the jump axis, jumps at the edge, and steers in the air to avoid overshooting.
- **Smoother, faster movement**: it aims at the furthest node on a straight verified line (hitbox-width checks, no edge hugging), and re-syncs its place on the route after knockback or overshoot.
- Search budgets raised (40k / 15k expansions) with a slightly larger per-tick slice.
- The direct-velocity fallback no longer stays on forever after one stall, and ignores stalls caused by a wall.

### 3D route lines
Real world-space lines (vanilla gizmos), drawn through walls: the route coloured by move type (walk cyan, parkour magenta, dig orange, pillar yellow, ladder green, drop blue), boxes on the cells that need more than walking, the destination beacon, and the end of the path. Toggles: Tools -> Navigate (route / marker / through walls). Falls back to particles if the gizmo API is unavailable.

### Parkour page (menu)
Checkpoints from where you stand or from the freecam crosshair, undo/clear, save and load by name (`config/nullclient/courses/*.json`). **Run with AI** paths to each checkpoint in turn without stopping on them; **Time myself** just times you. Live timer, per-checkpoint splits with the difference to your best run, best time saved per course. The course is drawn in the world: grey = ahead, yellow = next, green = done.

### Speedrun page (menu)
Goal buttons or any item id, count, Start/Stop, live timer, personal best per goal, recent runs (`config/nullclient/speedruns.json`), plus planning mode, fast movement, instant turn and 3D route toggles. A speedrun is the planner's Fastest mode aimed at one item; it is not a full-game route.

### Notes
- The previous README described a "Parkour map" with checkpoints and an AI-tab route arrow. Neither existed in the source; the checkpoint system above is new.
- `speedrun` still sets the planner to Fastest mode.

## Build

The included GitHub Actions workflow builds with Java 25 and Gradle 9.5.1. The local source archive is not a compiled JAR; build it with the repository workflow or an equivalent Java 25 / Gradle 9.5.1 environment.
