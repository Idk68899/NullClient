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

### Build page: hologram, materials, builder
`.ai build <design> [width] [length]` or the **Build** menu page shows the design as a hologram in the world (wireframe boxes through walls, colour by block type, arrows for the facing of pistons/observers/hoppers, red boxes for blocks that must be cleared, a white outline for the footprint). Move it (Here / Crosshair / X Y Z nudges), rotate, mirror, step through layers, read the materials list (have / need) and the verifier's findings, then **Build it** (or `.ai buildrun`).
- **Designs:** sugar cane farm, experimental auto cane farm (observer + piston per column with a dust relay), experimental cobblestone generator, shelter.
- **Invent:** `.ai invent sugar cane 600` (or the Invent box) searches the generator sizes, rejects anything that fails the verifier or exceeds the item budget, and picks the best yield per cost. It is a search over known modules, not free-form invention, and it says what it tried.
- **Verifier:** planting and hydration rules, flowing-water reach, facing on directional blocks, support under dust/torches, and a static check that a signal can reach every piston. It answers "can power get there", not "is the timing right".
- **Builder:** gathers every missing material with the normal planner (new recipes: piston, sticky piston, observer, hopper, repeater, comparator, dropper, dispenser, lever, redstone torch), clears the site, then places bottom-up. For pistons/observers/droppers it turns to the angle that gives the right facing, hoppers use the clicked side, fluids use a bucket it refills from natural water/lava within 24 blocks. Each placement is verified in the world; wrong ones are broken and retried; stubborn ones are skipped and reported.
- **Limits:** observers and comparators need nether quartz, which the planner cannot fetch yet. Everything here is untested in a running game.

### Fixes from the field logs
- **`speedrun` was never parsed as a verb**, so `speedrun diamond_chestplate` became the item `speedrun_diamond_chestplate` ("unknown item"). Fixed; it now routes to the speedrun task.
- **"no path" now says why** (destination chunk not loaded, nothing to stand on at the destination, own cell not standable, or how close it got and what likely blocked it) and, when no full route exists, walks to the nearest reachable point first instead of failing on the spot. `.ai why` shows the reason.
- **Parkour:** the follower no longer hops again after landing slightly off-centre, and jumps can be switched off (`.ai parkour off`, or Tools -> Parkour jumps).
- If a goal is in the sky (a floating block), the AI needs blocks in the inventory to pillar and may need `.ai` dig permissions; the diagnosis says so.

### Schematics
`.ai schem <https link | file name>` or the Build page. Reads Sponge `.schem` (v2/v3), Litematica `.litematic` and vanilla `.nbt` structures. Files are cached in `config/nullclient/schematics/`, so you can also drop files there. Links must be direct file links; pages that need a login or a click (most schematic sites) cannot be fetched. Air is skipped, so it places only what the file contains. Old `.schematic` files are not supported.

### Modules (ported from Autism Client, rebuilt on a new framework)
New **Modules** menu page: categories, one-click toggles, per-module settings, key binds (press the key; Esc clears), everything saved to `config/nullclient/modules.json`. `.ai mod <name> [on|off]` works from chat. Modules plug into one input hook and the same 3D overlay as the route and hologram, so nothing else was replaced.

| Module | What it does | Better than before |
|---|---|---|
| SafeWalk | auto-sneak at ledges | edge distance and hold time settings, look-down gate |
| AirJump | extra jumps in mid-air | cooldown, max jumps, power |
| AutoSprint | sprints when you walk forward | skips when eating/starving |
| Scaffold | blocks under you, looks ahead, towers | plain full blocks only, skips sand/gravel/containers, optional air-place |
| Surround | obsidian box around your feet | per-tick limit, re-centres first, falls back to any block |
| AirPlace | place the held block in empty air | range, hold-to-spam, delay |
| AutoTotem | totem in the off hand | health threshold, hotbar-first |
| AutoArmor | wears the best armor | scores armor + toughness + durability from real item attributes |
| AutoRespawn | respawns after a delay | |
| KillAura | full-strength hits on chosen targets | cooldown-aware, line of sight, FOV, smooth turning, friends list (`.ai friend add <name>`) |
| Trajectories | line + landing marker for bow, crossbow, trident, pearls, potions | uses your real draw, turns red on an entity hit |
| HoleESP | marks one-block bedrock/obsidian holes | colour by safety, radius and height settings |
| Waypoints | beams over saved spots, remembers where you died | `.ai wp add/del/list/go <name>` (go uses the pathfinder) |

Not ported (need rendering/packet mixins or are very large): Autism's custom ESP/chams, FreeLook, NoClip/Phase, packet tools, CrystalAura/AnchorAura, the multi-account bot system and its addon API.

**Licence note:** Autism Client is GPL-3.0. The module designs, probe geometry and projectile constants here follow its code, so if you distribute NullClient, treat the ported parts as GPL-3.0 as well and keep Autism's credit.

### Notes
- The previous README described a "Parkour map" with checkpoints and an AI-tab route arrow. Neither existed in the source; the checkpoint system above is new.
- `speedrun` still sets the planner to Fastest mode.

## Build

The included GitHub Actions workflow builds with Java 25 and Gradle 9.5.1. The local source archive is not a compiled JAR; build it with the repository workflow or an equivalent Java 25 / Gradle 9.5.1 environment.
