# Stage 2d-1: The `/noppes` Command Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a Brigadier `/noppes` command with the 1.12.2 subcommands that need no GUI, roles or quest data (`help`, `npc create|delete|reset|home|name`, `faction`, `slay`, `config freezenpcs`), plus exit tests showing that an NPC placed with the wand can be set up by command and NBT, saved and loaded, and still fights. Together these meet the Stage 2 exit criterion.

**Architecture:** `noppes.npcs.command.CommandNoppes` registers the tree on `RegisterCommandsEvent`. Each 1.12.2 `Cmd*` class becomes a small class with a `static LiteralArgumentBuilder<CommandSourceStack> build()` that `CommandNoppes` attaches. The command logic calls data APIs the port already has (`DataDisplay`, `DataAI`, `EntityCustomNpc.reset()`, `FactionRegistry`, `PlayerFactionPoints`). The freeze flag is a static on `CustomNpcs`, cleared on server start, and read in `EntityCustomNpc.aiStep`/`hurtServer`.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment, Brigadier; JUnit 5; NeoForge GameTests.

**Spec:** none written. On 2026-11-16 the user skipped the design questions and approved the scope in chat: Stage 2 items 7 (`/noppes`) and the exit criterion. Items 5, 6 and 8 (other items, blocks, controllers and the save import) go to later slices (Task 6 records them in the porting plan).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial` (master), `src/main/java/noppes/npcs/`:
- `command/CommandNoppes.java`, `api/CommandNoppesBase.java` (dispatch, permission levels), `command/CmdHelp.java`.
- `command/CmdNPC.java`, `command/CmdFaction.java`, `command/CmdSlay.java`, `command/CmdConfig.java` (`freezenpcs` only).
- `controllers/data/PlayerFactionData.java` `increasePoints` (73-88), `controllers/FactionController.java` `getFactionFromName` (185).
- `entity/EntityNPCInterface.java` lines 438 and 1282 (`FreezeNPCs` in `attackEntityFrom` and `onLivingUpdate`).

## Global Constraints

- **Sources:**
  - The 1.12.2 repo above is the source of truth; never modify it. Read its `origin/1.20.1` branch only to map names.
  - Copy code only from that repo (CC BY-NC 3.0) and the NeoForge MDK. No decompiled jars, no CannibalVox code.
- **APIs:** check them in `build/moddev/artifacts/neoforge-21.11.48-sources.jar`, extracted into the scratchpad `src/` (extract again if missing), never from memory. Permissions in 1.21.11: `Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)` for `requires`; `CommandSourceStack.withPermission(PermissionSet)`; `LevelBasedPermissionSet` for test sources. The wand already checks `Permissions.COMMANDS_GAMEMASTER`.
- **Command text:** replies are `Component.literal` English strings, using the 1.12.2 wording where it existed. Errors are Brigadier `SimpleCommandExceptionType`/`DynamicCommandExceptionType` with literal messages. Translation keys come with the lang port.
- **NBT keys:** no new keys. `npc home` writes `StartPosNew` and `HomeDimension` through the existing setters.
- **TDD:**
  - A failing GameTest or JUnit test comes first, watched failing for the right reason.
  - A test that passes before the change is a guard. Prove it with a mutation check and ledger the result.
  - The suite before this slice is 117 JUnit + 288 GameTests and must stay green. Known flakes (pre-existing, re-run once and note): `spawn_cycle_day_respawns_by_day`, `exit_kill_loot_xp_respawn`, `standing_body_random_look_turns_head`, `pausing_wanderer_starts_at_1122_pace`, `exit_ranged_npc_shoots_then_switches_to_melee`, `wanderer_outside_range_walks_home`.
- **Shell:** `set -o pipefail` in every piped command. Send long output to files and read the tail.
- **Commits:** commit locally after each task; never push.
- **Manual checks:** never run `runClient`. Client-visible checks go to "Manual runClient checks still owed" in `docs/PORTING_PLAN.md` (Task 6).
- **GameTest rules:**
  - New tests go in a new `src/main/java/noppes/npcs/gametest/NpcCommandGameTests.java` with register `FUNCTIONS` (arena `NpcCombatGameTests.ARENA`, `NpcCombatGameTests.MAX_TICKS`), registered in `NpcGameTests.register`/`registerInstances` like the others.
  - **Tests share one level and run in parallel inside a batch.** Every NPC a command looks up gets a name unique to its test (prefix the test's short name, e.g. `CmdHomeA`). `slay` tests use a range ≤ 12 around the arena centre. Faction tests target their mock player by UUID, never by name or `@p`. Each test removes its mock players with `server.getPlayerList().remove(player)` before `succeed()`.
  - Batches run one after another, grouped by environment (`GameTestRunner.runBatch`). A test that flips a server-wide flag runs in its own environment (Task 5).
  - Set NPC data at spawn. `GameTestHelper.spawn` makes mobs persistent. Never register `onEachTick` inside a scheduled callback.
- **Test helper** (Task 1 creates it in `NpcCommandGameTests`; every task uses it):
  - `record CommandRun(int result, List<String> messages, @Nullable String error)`.
  - `static CommandRun run(GameTestHelper h, Vec3 rel, String command)` runs as the server source at `h.absoluteVec(rel)` in `h.getLevel()` with the gamemaster permission set. It captures the messages through a recording `CommandSource` and executes with `server.getCommands().getDispatcher().execute(command, source)`. A `CommandSyntaxException` is caught into `error` (its `getRawMessage().getString()`), with `result` -1.
  - `static CommandRun run(GameTestHelper h, Vec3 rel, String command, PermissionSet permissions)` does the same with the given permissions.

## Proposed rulings (approved by the user 2026-11-16, all eight; execution: subagent-driven)

1. **Permissions** (merge). Every subcommand except `help` requires gamemaster level 2, the same check as the wand. In 1.12.2 a creative-mode player counted as level 2, or 4 in singleplayer, so any creative player on a server could run `/noppes slay`; the port drops that and uses vanilla op levels only. 1.12.2's `NoppesCommandOpOnly` config (level 4) is not ported until the config port. Cost if wrong: creative non-op builders lose the commands.
2. **NPC lookup** (fix). `<name>` is a Brigadier `string()`, so it is one word or a quoted name. Case is ignored, and `_` or `%` in the argument also matches a space. The nearest matching NPC within 80 blocks of the source position, in the source's level, is used. The 1.12.2 bugs fixed: `create` turned `%` into a space while the lookup only accepted `_`, so `Bob%Smith` was never found again; and a `selectedNpc` field kept a stale NPC after a failed call. Cost if wrong: none.
3. **`npc create`** (fix). It spawns the NPC centred on the source's block (1.12.2 used the block corner, half inside the neighbour) with yaw 0 and spawn reason `COMMAND`. `%` in the name becomes a space, as in 1.12.2. Cost if wrong: none.
4. **`npc home` also sets the home dimension** to the NPC's current level (player-friendly). 1.12.2 set only the block. Since 2c-1, an NPC whose `HomeDimension` points elsewhere would teleport to that dimension, to coordinates meant for this one. Cost if wrong: none for NPCs in their home dimension.
5. **Faction points** (fix):
   - `add` and `subtract` apply the signed amount and clamp the total at 0. In 1.12.2 the amount was clamped to ≥ 0, so `subtract` never did anything and `add -5` was a no-op; a total ≤ 0 removed the entry, so it read back as the faction default.
   - `set` clamps at 0 (the 2b-1 rule).
   - `reset` stores the faction default; `drop` removes the entry, so it reads back as the default.
   - `<faction>` is an id first, then a name ignoring case (1.12.2).
   - Players are online players only (`EntityArgument.players()`, selectors work). 1.12.2 also edited offline players by name; that waits for the player-data controller.
   - Every subcommand replies once per player (1.12.2 replied only for `add` and `drop`).
   - The 1.12.2 `FactionUpdateEvent` and the client sync packet are not ported (stages 3 and 5).
   - Cost if wrong: scripts relying on `subtract` being a no-op break (unlikely).
6. **`slay`** (fix + mechanics):
   - Arguments: one or more type words, then an optional range (last word; default 120). Types: `all` (every living entity), `mobs` (`Enemy`, which covers 1.12.2's monster, ghast and dragon), `animals` (`Animal`, sparing `Horse` as 1.12.2), `items`, `xporbs`, `npcs`, or any entity type id with or without `minecraft:` (living types only).
   - Players and tamed pets (`TamableAnimal.isTame()`, `AbstractHorse.isTamed()`) are never slain. NPCs are slain only with `npcs`.
   - Removal is `discard()` (no drops, no death event, like 1.12.2 `isDead = true`). Reply: `<n> entities deleted`.
   - Fixed: an unknown type is now an error and nothing is removed. 1.12.2 ignored typos silently, and logged a stack trace whenever the last word was not a number.
   - Cost if wrong: none.
7. **`config freezenpcs [true|false]`** (merge):
   - The flag is not saved (1.12.2) and is cleared on `ServerStartingEvent`. The 1.12.2 static survived between singleplayer worlds in one game session.
   - While frozen, the server half of `EntityCustomNpc.aiStep` returns at once: no goals, movement, gravity, regen or respawn (1.12.2 `onLivingUpdate`). Damage is refused (1.12.2), except damage tagged `#minecraft:bypasses_invulnerability` (void, `/kill`). That exception is player-friendly: 1.12.2 refused even void damage, so `/kill` could not remove a frozen NPC.
   - With no argument it replies `Frozen NPCs: <value>`; with one it replies `FrozenNPCs is now <value>`.
   - Cost if wrong: none.
8. **Not ported in this slice:**
   - `npc owner`: needs roles.
   - `npc visible`: no effect until the stage 4 renderer.
   - `clone`: needs the clone controller (next slice).
   - `dialog`, `quest`, `script`, `scene`, `schematics`, `mark`, `players`, `dimensions`, `heapanalyzer`, and every `config` subcommand except `freezenpcs`.
   - `help` lists only ported commands the sender may use.

## Review Focus

1. **Parallel tests in one level:** a command must not touch another test's entities. The unique names and small ranges in the GameTest rules cover this, and Task 4 `slay_spares_entities_outside_range` tests it.
2. **Sources with no player** (console, command block): `npc create` and `npc home` without coordinates use the source position. Every test runs as the server source, so this path is covered throughout.
3. **Two NPCs with the same name:** the nearest one is used. Task 1 `npc_lookup_picks_nearest`.
4. **`/data merge` on a live, hurt NPC:** health and home must survive, and the AI settings must take effect on the next tick. Task 6 `data_merge_keeps_health_and_home` and `data_merge_moving_state_wanders`.
5. **A faction picked by a name with spaces or an id that is also a name:** the id wins, then the name ignoring case. Task 3 `faction_by_id_or_name`.

---

### Task 1: `/noppes` root, `help`, NPC lookup, `npc create|delete|reset`

**Files:**
- Create: `src/main/java/noppes/npcs/command/CommandNoppes.java`, `src/main/java/noppes/npcs/command/CmdNpc.java`.
- Create: `src/test/java/noppes/npcs/command/CmdNpcTest.java`.
- Create: `src/main/java/noppes/npcs/gametest/NpcCommandGameTests.java`; modify `NpcGameTests.register`/`registerInstances`.
- Modify: `src/main/java/noppes/npcs/CustomNpcs.java` (subscribe `CommandNoppes::register` to `RegisterCommandsEvent` on `NeoForge.EVENT_BUS`).
- Modify: `src/main/java/noppes/npcs/entity/NpcSpawner.java` (overload with a spawn reason).

**Interfaces:**
- Produces:
  - `CommandNoppes.register(RegisterCommandsEvent)`; `CommandNoppes.HELP`: an ordered `List<HelpEntry>` with `record HelpEntry(String name, String description, List<String[]> subcommands)` (each `String[]` is `{name, desc}`), which later tasks add to.
  - `CmdNpc.build()`; `static boolean CmdNpc.nameMatches(String npcName, String arg)`; `static EntityCustomNpc CmdNpc.find(CommandSourceStack source, String arg) throws CommandSyntaxException` (error `Npc "<arg>" was not found`).
  - `NpcSpawner.spawnAt(ServerLevel level, BlockPos ground, float yaw, EntitySpawnReason reason)`; the old 3-argument method calls it with `SPAWN_ITEM_USE`.
  - The `CommandRun` helper (Global Constraints).

Semantics:
- `nameMatches`: compare `npcName` with `arg` after replacing `_` and `%` in `arg` by spaces, ignoring case (ruling 2).
- `find`: NPCs of class `EntityCustomNpc` in `AABB(sourceBlock).inflate(80)` of `source.getLevel()`, nearest to `source.getPosition()`.
- `npc <name> create`: `NpcSpawner.spawnAt(level, BlockPos.containing(source.getPosition()).below(), 0f, COMMAND)`, then `display.setName(name.replace('%', ' '))`. `<name>` is not looked up.
- `delete`: `discard()`. `reset`: `reset()`. Each replies with one line and returns 1.
- `/noppes` with no arguments, and `/noppes help`, print `------Noppes Commands------` and then `<name>: <description>` for each `HELP` entry the source may use. `/noppes help <command>` prints `------<command> SubCommands------` and then `<sub>: <desc>`. An unknown command gives the error `Unknown command <command>`. The help needs no permission; `npc` and the later commands require gamemaster.

- [ ] **Step 1: Write the failing tests.**
  - JUnit `CmdNpcTest`: `nameMatches("Bob Smith", "bob_smith")`, `nameMatches("Bob Smith", "Bob%Smith")`, `nameMatches("Bob Smith", "Bob Smith")` are true; `nameMatches("Bob", "Bobby")` and `nameMatches("Bob_Smith", "Bob Smith")` are false.
  - GameTest `npc_create_spawns_named_npc_centred`: `run(h, (16.5, 1, 16.5), "noppes npc CmdCreate%A create")` gives result 1 and exactly one NPC named `CmdCreate A`. Its feet are within 0.01 of the source block centre (x and z), its yaw is 0 and its start pos is that block.
  - GameTest `npc_lookup_picks_nearest`: two NPCs named `CmdNear`, at dx 2 and dx 9 from the source. `run(..., "noppes npc CmdNear delete")` removes the dx 2 one only. A second run removes the other.
  - GameTest `npc_unknown_name_fails`: `run(..., "noppes npc CmdNobody reset")` has error `Npc "CmdNobody" was not found`.
  - GameTest `npc_reset_restores_health`: an NPC `CmdReset` hurt to 5 health with a target set; after `noppes npc CmdReset reset` its health is max and it has no target.
  - GameTest `npc_command_needs_gamemaster`: with `LevelBasedPermissionSet.ALL` (level 0) the `delete` of an NPC `CmdPerm` fails and the NPC is still there. `run(..., "noppes help", level 0)` succeeds, and its messages include no `npc:` line. At gamemaster level they include `npc: NPC operation`.
  - GameTest `help_lists_npc_subcommands`: the messages of `noppes help npc` include `create: Creates an NPC`, `delete: Delete an NPC` and `reset: Resets the npc`. `noppes help nope` has error `Unknown command nope`.
- [ ] **Step 2: Run, expect FAIL** (`./gradlew test` for the JUnit: missing class; `$L/check.sh` for the GameTests: unknown command `noppes`).
- [ ] **Step 3: Implement** `CommandNoppes`, `CmdNpc` (these three subcommands), the spawner overload and the event wiring.
- [ ] **Step 4: Run the whole suite** (`$L/check.sh`), expect PASS.
- [ ] **Step 5: Commit**: "Port the /noppes root, help and npc create/delete/reset".

### Task 2: `npc home`, `npc name`

**Files:**
- Modify: `CmdNpc`, `NpcCommandGameTests`.

**Interfaces:**
- Consumes: `CmdNpc.find`, `CommandNoppes.HELP` (Task 1); `EntityCustomNpc.setHomeDimension(String)`, `getHomeDimension()`, `DataAI.setStartPos(BlockPos)`.

Semantics:
- `npc <name> home [<pos>]`: `<pos>` is a `BlockPosArgument.blockPos()` (relative `~` works); without it, `BlockPos.containing(source.getPosition())`. Calls `ai.setStartPos(pos)` and `setHomeDimension(npc.level().dimension().identifier().toString())` (ruling 4; check the 1.21.11 name of the `ResourceKey` id getter in the sources).
- `npc <name> name <newName>`: `<newName>` is `greedyString()`, stored as typed (spaces kept).
- Help entries: `home: Set Home (respawn place)`, `name: Set NPC name`.

- [ ] **Step 1: Write the failing GameTests.**
  - `npc_home_sets_start_pos`: an NPC `CmdHomeA` at dx 0. `noppes npc CmdHomeA home <abs x> <abs y> <abs z>` (the block at dx 5, rel y 1) makes `ai.getStartPos()` equal that block, and its home dimension `minecraft:overworld`. Without coordinates (the source at dx -3), it is the source's block.
  - `npc_home_moves_npc_home`: a standing NPC `CmdHomeB` with the default `ReturnToStart`. After `home` to the block at dx 6, `isVeryNearAssignedPlace()` holds within 300 ticks.
  - `npc_home_replaces_foreign_home_dimension`: an NPC `CmdHomeC` with `setHomeDimension("minecraft:the_nether")`. After `home` with no coordinates its home dimension is `minecraft:overworld`, and at tick +40 it is still in the test level.
  - `npc_name_sets_display_name`: `noppes npc CmdName name Gate Guard` makes `display.getName()` equal `Gate Guard`. Then `noppes npc Gate_Guard name CmdName2` finds it again and renames it.
- [ ] **Step 2: Run, expect FAIL** (unknown subcommand).
- [ ] **Step 3: Implement** `home` and `name`.
- [ ] **Step 4: Run the whole suite**, expect PASS.
- [ ] **Step 5: Commit**: "Port /noppes npc home and name".

### Task 3: `faction`

**Files:**
- Create: `src/main/java/noppes/npcs/command/CmdFaction.java`, `src/test/java/noppes/npcs/faction/PlayerFactionPointsTest.java`.
- Modify: `src/main/java/noppes/npcs/faction/PlayerFactionPoints.java`, `src/main/java/noppes/npcs/faction/FactionRegistry.java`, `CommandNoppes`, `NpcCommandGameTests`.

**Interfaces:**
- Produces:
  - `PlayerFactionPoints.add(Faction faction, int delta)`: `set(faction.id, get(faction) + delta)`. Use a long or `Math.addExact` with saturation, so `Integer.MAX_VALUE` does not wrap.
  - `PlayerFactionPoints.remove(int factionId)`.
  - `FactionRegistry.find(String idOrName)`: `@Nullable Faction`, id first, then the name ignoring case.
  - `CmdFaction.build()`.

Semantics: `noppes faction <players> <faction> add|subtract|set <points> | reset | drop` (ruling 5). `<players>` is `EntityArgument.players()`; `<faction>` is `StringArgumentType.string()`, suggesting every faction id and name. Points come from `player.getData(NpcAttachments.FACTION_POINTS)`. An unknown faction gives the error `Unknown FactionID "<arg>"`. Replies, one per player:
- `<n> points added to player "<name>" Faction ID: <id>`
- `<n> points subtracted from player "<name>" Faction ID: <id>`
- `Player "<name>" Faction ID: <id> set to <points>`
- `Player "<name>" Faction ID: <id> reset to <points>`
- `Player "<name>" has Faction ID: <id> removed`
Returns the number of players. Help entry `faction: Faction operations` with `add: Add points`, `subtract: Subtract points`, `set: Set points`, `reset: Reset points to default`, `drop: Drop relationship`.

- [ ] **Step 1: Write the failing tests.**
  - JUnit `PlayerFactionPointsTest`, with a faction `new Faction(1, "F", 0, 1000)`:
    - `add(f, 50)` on an empty record gives `get(f) == 1050`.
    - `add(f, -2000)` gives 0.
    - `add(f, Integer.MAX_VALUE)` twice gives `Integer.MAX_VALUE`.
    - After `set(1, 10)`, `remove(1)` gives `get(f) == 1000`.
  - GameTest `faction_add_subtract_set_reset_drop`: a mock server player (`h.makeMockServerPlayerInLevel()`). Against faction 1 (default 1000), by UUID: `add 50` → 1050; `subtract 100` → 950; `subtract 5000` → 0; `set 300` → 300; `set -5` → 0; `reset` → 1000; `set 7`, then `drop` → `get` reads 1000. Each run returns 1 and replies one line.
  - GameTest `faction_by_id_or_name`: register a faction with id 7 named `2`, and one with id 8 named `Blue Guard`. `"2"` resolves to faction 2 (the id wins); `"blue guard"` (quoted) resolves to id 8; `"nope"` has error `Unknown FactionID "nope"`. Remove both test factions at the end. If `FactionRegistry` has no `remove`, add `remove(int)`, since registry state outlives the test.
  - GameTest `faction_points_change_npc_attitude`: an NPC of faction 1 and the mock player. After `set 0`, `FactionChecks.isAggressiveToPlayer(npc.getFaction(), player)` holds; after `reset`, it does not.
- [ ] **Step 2: Run, expect FAIL** (missing methods; unknown subcommand).
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run the whole suite**, expect PASS.
- [ ] **Step 5: Commit**: "Port /noppes faction".

### Task 4: `slay`

**Files:**
- Create: `src/main/java/noppes/npcs/command/CmdSlay.java`, `src/test/java/noppes/npcs/command/CmdSlayTest.java`.
- Modify: `CommandNoppes`, `NpcCommandGameTests`.

**Interfaces:**
- Produces:
  - `record CmdSlay.Request(List<String> types, int range)`.
  - `static CmdSlay.Request CmdSlay.parse(String args) throws CommandSyntaxException`: split on whitespace and lowercase. A last word that is a non-negative int is the range (default 120). With no type left, the error is `No type given`.
  - `CmdSlay.build()`.

Semantics (ruling 6):
- `<types>` is `greedyString()`, suggesting `all mobs animals items xporbs npcs` and every living entity type id (path only for `minecraft`).
- A type that is none of the keywords and matches no entity type id (try it as given, then with `minecraft:`) gives the error `Unknown type <word>`, and nothing is removed.
- The box is `AABB(sourceBlock).inflate(range)` in `source.getLevel()`.
- Living entities are matched by the keyword classes or by `EntityType` key. Players, tame pets and (without `npcs`) NPCs are skipped; `animals` skips `Horse`. With `items` / `xporbs`, `ItemEntity` / `ExperienceOrb` in the box are also removed.
- Each entity is counted once. Reply `<n> entities deleted`; return n.
- Help entry: `slay: Kills given entity within range. Also has all, mobs, animal options. Can have multiple types`.

- [ ] **Step 1: Write the failing tests.**
  - JUnit `CmdSlayTest`:
    - `parse("mobs Animals 30")` gives types `[mobs, animals]`, range 30.
    - `parse("minecraft:Zombie")` gives `[minecraft:zombie]`, range 120.
    - `parse("30")` and `parse("")` throw.
  - GameTest `slay_mobs_spares_animals_players_npcs`, with the source at the centre: a zombie at dx 3, a ghast at dx -4 rel y 2, a pig at dx 2, a default NPC at dx -2 and a `TestPlayer` at dz 3. `noppes slay mobs 8` returns 2; the zombie and ghast are removed, the rest remain. Discard the `TestPlayer` at the end.
  - GameTest `slay_animals_spares_tame_and_horses`: a pig, a tamed wolf (`tame(player)` with the mock server player) and a horse. `slay animals 8` removes only the pig.
  - GameTest `slay_npcs_and_type_ids`: NPCs at dx 2 and dx 4 and a cow. `slay cow 8` removes the cow only; `slay npcs 8` removes both NPCs.
  - GameTest `slay_items_and_orbs`: an `ItemEntity` and an `ExperienceOrb` at dx 2. `slay items xporbs 8` returns 2.
  - GameTest `slay_unknown_type_removes_nothing`: a zombie at dx 2. `slay zombi 8` has error `Unknown type zombi`, and the zombie remains.
  - GameTest `slay_spares_entities_outside_range`: a zombie at dx 3 and one at dx 12. `slay zombie 6` removes only the dx 3 one.
- [ ] **Step 2: Run, expect FAIL.**
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run the whole suite**, expect PASS.
- [ ] **Step 5: Commit**: "Port /noppes slay".

### Task 5: `config freezenpcs`

**Files:**
- Create: `src/main/java/noppes/npcs/command/CmdConfig.java`.
- Modify: `CustomNpcs` (`public static volatile boolean freezeNpcs`, cleared in `onServerStarting`), `EntityCustomNpc` (`aiStep`, `hurtServer`), `CommandNoppes`, `NpcCommandGameTests` (a new register `FROZEN` in its own environment `customnpcs:frozen`, an empty `AllOf()` registered under that id, arena data), `NpcGameTests` (register it).

Semantics (ruling 7):
- `aiStep`: on the server, when `CustomNpcs.freezeNpcs`, return before any other server logic and before `super.aiStep()`. The client half is unchanged.
- `hurtServer`: when frozen, return false unless `source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)`.
- The help entry is `config: Some config things you can set`, with `freezenpcs: Freezes/Unfreezes npcs`.

- [ ] **Step 1: Write the failing GameTest** `freeze_stops_ai_and_damage` (in `FROZEN`, the only test in that batch):
  - Spawn a wandering NPC (`MovingState` 1, `WalkingRange` 6, `MovingPause` false) on the floor and a second NPC at rel y 3 (`ReturnToStart` off).
  - At tick 5, `noppes config freezenpcs true`, then record both positions.
  - At tick 60, record whether the NPCs moved more than 0.01 from the recorded positions and the result of `npc.hurtServer(level, damageSources().generic(), 5)`.
  - Then `noppes config freezenpcs false`, and only after that assert: none moved, the hurt returned false, and `noppes config freezenpcs` with no argument replies `Frozen NPCs: false`.
  - At tick 61, `hurtServer` with `damageSources().fellOutOfWorld()` while frozen again returns true. Unfreeze before asserting.
  - At tick 100, the high NPC has fallen (feet ≤ rel 0.1).
  - Nothing may leave the flag set: compute every result first, unfreeze, then assert.
- [ ] **Step 2: Run, expect FAIL** (unknown command).
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run the whole suite**, expect PASS.
- [ ] **Step 5: Commit**: "Port /noppes config freezenpcs".

### Task 6: Stage 2 exit tests, porting plan

**Files:**
- Modify: `NpcCommandGameTests` (register `LONG` with `NpcMovementGameTests.LONG_TICKS` if a test needs it), `docs/PORTING_PLAN.md`.

**Interfaces:**
- Consumes: `NpcSpawner.spawnAt` (the wand's path), `NpcCombatGameTests` helpers, `TestPlayer`, `NpcGameTests.saveNpc`/`loadNpc` (package-visible).

Exit criterion → tests:

| Criterion | Test |
|---|---|
| an NPC can be placed with the wand | `wand_spawns_npc_with_permission` (2a, exists) |
| saves/loads | `full_data_round_trip` (2b, exists), `exit_configured_npc_round_trip` |
| fights | `exit_configured_npc_fights` |
| follows AI settings set by command | `npc_home_moves_npc_home` (Task 2), `exit_configured_npc_fights` |
| … or by NBT | `data_merge_moving_state_wanders`, `data_merge_movement_type_flies`, `summon_with_ai_nbt_flies` |

- [ ] **Step 1: Write the GameTests.**
  - `data_merge_moving_state_wanders` (LONG): a default NPC spawned with `NpcSpawner.spawnAt`. At tick 5, `data merge entity <uuid> {MovingState:1,WalkingRange:5,MovingPause:0b}`. Between ticks 10 and 1200 it moves more than 1.5 blocks from its start, and stays within 6.5 horizontally.
  - `data_merge_movement_type_flies`: at tick 5, `data merge entity <uuid> {MovementType:1}`. From tick 8 its navigation is an `NpcFlyingNavigation`.
  - `summon_with_ai_nbt_flies`: `summon customnpcs:customnpc <x> <y+3> <z> {MovementType:1,ReturnToStart:0b}`. Over ticks 20-100 its feet stay ≥ rel y 2.5.
  - `data_merge_keeps_health_and_home`: an NPC hurt to 8 health (max 20), with start pos set to the block at dx 3. After `data merge entity <uuid> {AggroRange:20}`, the health is 8, the start pos is unchanged and `stats.getAggroRange()` is 20.
  - `exit_configured_npc_fights`: `NpcSpawner.spawnAt` an NPC, then:
    1. `noppes npc <its name> name ExitGuard`;
    2. `noppes npc ExitGuard home ~ ~ ~` (the source at the NPC);
    3. `data merge entity <uuid> {FactionID:2,ChanceBlockDamage:0f}`.
    A survival `TestPlayer` at dx 4 is hurt within 200 ticks; discard it at the end.
  - `exit_configured_npc_round_trip`: an NPC set up as in `exit_configured_npc_fights`, plus `MovingState:1`. After save + load, the copy has name `ExitGuard`, the same start pos, `MovingState` 1 and faction 2.
- [ ] **Step 2: Run them**, then the whole suite. Several may pass at once (guards over 2b/2c behaviour). Mutation-check `data_merge_moving_state_wanders` by skipping `applyAi()` in `readAdditionalSaveData`, and `exit_configured_npc_fights` by skipping the `FactionID` load. Ledger the results.
- [ ] **Step 3: Update `docs/PORTING_PLAN.md`:**
  - Add a **2d-1 ✅** paragraph: what was ported, the user rulings, fixed 1.12.2 bugs, review fixes and deferred minors.
  - In the numbered Stage 2 list, mark items 1-4 and 7 as done. Note that the Stage 2 exit criterion is met.
  - Add an outline of the next slices:
    - **2d-2:** clones (`ServerCloneController`, `/noppes clone`, reading 1.12.2 clone files).
    - **2d-3:** dialogs and quests (controllers, `SavedData`, import of the 1.12.2 `customnpcs/` folder, `/noppes dialog|quest`).
    - **2d-4:** transport, bank and mail.
    - Items and blocks that only open a GUI move to stages 3/4. The pather's block click, the soulstones and the mounter may join a 2d slice.
  - Add a 2d-1 entry to "Manual runClient checks still owed": `/noppes` tab-completes its subcommands, NPC names, faction ids and names, and slay types; an NPC made with `/noppes npc Bob create` appears centred on your block; `freezenpcs true` stops NPCs in place with no client jitter.
- [ ] **Step 4: Commit**: "Finish stage 2d-1: exit tests and porting plan".

### End of slice

- **Tests:** GameTests run 3 times, green each time (ledger each run's counts; known flakes re-run once and noted).
- **Review:** one fresh Opus reviewer reads the diff from the slice base to HEAD, with this plan's Review Focus and the ledger rulings. Then one fix pass for Critical/Important findings, re-graded by their effect on players, each fix RED → GREEN with its own test. Minors go to the ledger as deferred.
- **Docs:** `docs/PORTING_PLAN.md` gets the review fixes and deferred minors in the 2d-1 paragraph.
- **Final report:** "Rulings I made" (each with its cost if wrong), "Deferred minors", the JUnit and GameTest counts, and that nothing was pushed.

**Executor setup:**
- The ledger lives at `.superpowers/sdd/2026-11-16-stage-2d1-noppes-command/progress.md`. Its first line names this plan; the second names the executor and the base commit (`c3da085` or later). Write the plan path to `plan-path` in the same directory, and the Global Constraints to `global-constraints.md`.
- Copy `check.sh` from `.superpowers/sdd/2026-11-15-stage-2c4-flying-swimming/` and change its `L=` line to `L=.superpowers/sdd/2026-11-16-stage-2d1-noppes-command`.
- `$L` in the commands above is that directory.
