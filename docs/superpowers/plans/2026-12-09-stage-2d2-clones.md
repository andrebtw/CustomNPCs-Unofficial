# Stage 2d-2: Clones Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a server-side clone store compatible with the 1.12.2 `customnpcs/clones/<tab>/<name>.json` folder, an
importer that upgrades 1.12.2 clone data to the port's NPC format, and `/noppes clone add|del|list|spawn|grid`.

**Architecture:** package `noppes.npcs.clone`. `CloneText` reads and writes the 1.12.2 `NBTJsonUtil` text format.
`CloneStore` owns one root folder (files, safe names, atomic writes, `cleanTags`). `LegacyCloneUpgrader` turns a
1.12.2 compound into a 1.21.11 one (vanilla DataFixer for item stacks, explicit key mapping, logged drops).
`CmdClone` attaches to the 2d-1 `/noppes` tree and gets the store for the server's world.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment, Brigadier, DataFixerUpper; JUnit 5;
NeoForge GameTests.

**Spec:** `docs/superpowers/specs/2026-12-09-stage-2d2-clones-design.md` (read it first; it holds the goals, the fixed
1.12.2 bugs, non-goals and anti-goals this plan implements).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`:
`controllers/ServerCloneController.java`, `command/CmdClone.java`, `util/NBTJsonUtil.java`,
`util/Util.java` (`sanitizeFilename`, `deleteColor`), `entity/EntityNPCInterface.java` `writeEntityToNBT`,
`entity/data/*` `writeToNBT` (the 1.12.2 keys), `client/gui/SubGuiNpcMobSpawnerSelector.java` (tabs 1–9).

## Global Constraints

- The 1.12.2 repo is the source of truth; never modify it. Copy code only from it (CC BY-NC 3.0) and the NeoForge MDK.
  No decompiled jars, no CannibalVox code.
- Check every API in `build/moddev/artifacts/neoforge-21.11.48-sources.jar` (extract into the scratchpad), never from
  memory. In particular: `DataFixers.getDataFixer()`, `References.ITEM_STACK`, `NbtOps`, `SharedConstants`
  data-version getter, `LevelResource`, `TagValueInput/TagValueOutput`.
- Clone root: `server.getWorldPath(LevelResource.ROOT).resolve("customnpcs/clones")`. Layout `<root>/<tab>/<name>.json`.
- Tabs are 1–9 (the 1.12.2 clone GUI). Brigadier `IntegerArgumentType.integer(1, 9)`.
- 1.12.2 data version: **1343**. A clone file without a top-level int `DataVersion` is 1.12.2 data; native files carry
  the current data version.
- No new NBT keys on the NPC. The importer adapts old data to the port's format (stage 2b), never the reverse.
- Commands: gamemaster (`Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)`, as `CmdFaction`), `Component.literal`
  English replies, literal Brigadier errors, `HELP` entry in `CommandNoppes`. Any new custom `ArgumentType` must be
  registered like `NpcNameArgument`; `command_tree_can_be_synced_to_clients` must stay green.
- NPC lookup reuses 2d-1: `NpcNameArgument`, `CmdNpc.find` (80 blocks, nearest), `CmdNpc.nameMatches`.
- **TDD:** a failing test first, watched failing for the right reason. A test that passes before the change is a guard:
  prove it with a mutation check and ledger the result.
- The suite before this slice is 127 JUnit + 320 GameTests and must stay green. Known flakes (re-run once and note):
  `spawn_cycle_day_respawns_by_day`, `exit_kill_loot_xp_respawn`, `standing_body_random_look_turns_head`,
  `pausing_wanderer_starts_at_1122_pace`, `exit_ranged_npc_shoots_then_switches_to_melee`,
  `wanderer_outside_range_walks_home`, `flying_wanderer_under_low_ceiling_is_unharmed`.
- **GameTest rules (2d-1):** tests share one level and one world folder and run in parallel inside a batch. Every NPC
  name and every clone name is unique to its test (prefix the test's short name, e.g. `GtSpawnA`). Clone files a test
  writes are deleted in `finally`. Command tests use the `run(...)` helper in `NpcCommandGameTests`. New GameTests go in
  a new `src/main/java/noppes/npcs/gametest/NpcCloneGameTests.java` with register `FUNCTIONS` (arena
  `NpcCombatGameTests.ARENA`, `NpcCombatGameTests.MAX_TICKS`), registered in `NpcGameTests.register`/`registerInstances`.
- **Shell:** `set -o pipefail` in every piped command; long output to files, read the tail.
- **Commits:** commit locally after each task; never push. Never run `runClient`; client-visible checks go to
  "Manual runClient checks still owed" in `docs/PORTING_PLAN.md` (Task 6).

## Proposed rulings (approved by the user 2026-12-09, all nine; execution: subagent-driven)

1. **Format:** keep the 1.12.2 text format and layout for native files too, marked by a top-level `DataVersion`, so one
   folder holds old and new clones and can be copied either way. Cost if wrong: files are not plain SNBT.
2. **Upgrade path:** vanilla DataFixer (`References.ITEM_STACK`, 1343 → current) for every item compound the port reads
   with `ItemStack.CODEC`; an explicit key map for CustomNPCs keys reshaped in stage 2b; vanilla `LivingEntity` keys
   that 1.21.11 cannot read (old `Attributes` names, `HandItems`, `ArmorItems`, `ActiveEffects`, old `UUID` forms) are
   dropped, because the NPC's gear and attributes come from its own data. Cost if wrong: a 1.12.2 potion effect on a
   saved NPC is lost.
3. **Loading never rewrites a 1.12.2 file.** Only `add` writes, and it writes native data.
4. **`add` saves only the nearest matching NPC** (1.12.2 overwrote one file with every match in range).
5. **Position syntax:** vanilla `BlockPosArgument`; the 1.12.2 `world:x,y,z` form is dropped in favour of
   `/execute in <dimension> run noppes clone …`. The 0,0,0 "Location needed" refusal is removed.
6. **Spawned clones** stand centred on their block with yaw 0, start position = that block, home dimension = the
   source's level (2d-1 rulings 3 and 4), spawn reason `COMMAND`.
7. **`grid`** is capped at length and width 1–32. Each column searches from 2 below to 8 above the target for a solid
   block with a non-solid block above it (1.12.2: "causes suffocation"; port: `isSuffocating`), else uses the target.
8. **Names:** clone file names keep their case; lookups ignore case and apply the 2d-1 `_`/`%` rules. A name is
   rejected (error `Invalid clone name "<name>"`) if it is empty, longer than 64 characters, or contains anything but
   letters, digits, space, `_`, `-`, `.`, `'`, `(`, `)`; colour codes (`§x`) are stripped first; `.` and `..` alone are
   invalid. Every resolved path must stay under the root.
9. **Not ported:** mob cloner item and GUI, client clone packets, `ICloneHandler` scripting API, clone spawner jobs,
   `CloneSpawnData`, soulstones, mounter, the pre-1.12 `clonednpcs.dat` migration.

## Review Focus

1. **Path escape:** `clone add Bob 1 ../../level` or a name with `/`, `\`, `:` or a NUL is rejected and writes nothing
   outside the root. Task 2 `rejects_names_that_escape_the_root`.
2. **Malformed old file:** a truncated or non-JSON `.json` in a tab folder gives `Clone "<name>" could not be read`
   for that clone; `list` still lists the others and `spawn` of another clone works. Task 2 `malformed_file_fails_alone`
   and Task 5 `spawn_malformed_clone_fails_cleanly`.
3. **Unknown modded item in an old clone:** the NPC still loads, the item slot is empty, one warning names the clone
   and the item id. Task 3 `unknown_item_is_dropped_and_logged`.
4. **Same name, different case, on disk** (`Bob.json` and `bob.json` from an old Linux server): `list` shows both,
   lookup picks the exact-case match first, then the first case-insensitive match in sorted order. Task 2
   `case_collision_prefers_exact`.
5. **Two parallel tests writing the same tab:** unique clone names keep them apart; `list` assertions use
   `contains`, never list size. Enforced by the GameTest rules; Task 4 `list_shows_saved_clone`.

---

### Task 1: `CloneText` — the 1.12.2 clone text format

**Files:**
- Create: `src/main/java/noppes/npcs/clone/CloneText.java`
- Test: `src/test/java/noppes/npcs/clone/CloneTextTest.java`

**Interfaces:**
- Produces: `static CompoundTag CloneText.parse(String text) throws CloneText.ParseException`;
  `static String CloneText.write(CompoundTag tag)`; `static class ParseException extends Exception` (message includes
  line and position, as 1.12.2 `JsonFile.getCurrentPos`).

Read `NBTJsonUtil` in full. `parse` must accept every form `NBTJsonUtil.Convert(NBTTagCompound)` writes: compounds,
lists, typed arrays (`[B;…]`, `[I;…]`, `[L;…]`) and the 1.12.2 inference of int/byte/long lists into arrays, quoted
strings with `\"` and `\\` escapes, and the numeric suffixes it writes (check `ReadTag`/`ReadValue` for the exact set:
`b`, `s`, `L`, `f`, `d`, none for int). `write` produces the same format with tab indentation, so a 1.12.2 build could
read it. Note 1.12.2's `ReadValue` reads long arrays through `getByte()` (a bug); `parse` keeps the long values.

- [ ] **Step 1: Write the failing tests** (`CloneTextTest`):
  - `parses_every_value_form`: a literal 1.12.2-style text with a byte `1b`, short `2s`, int `3`, long `4L`, float
    `5.5f`, double `6.25d`, string `"a \"q\" b"`, nested compound, list of compounds, `[B;1b,2b]`, `[I;1,2]`,
    `[L;3L,4L]` parses to the matching tag types and values (long array keeps 3 and 4).
  - `round_trips`: `parse(write(t))` equals `t` for a compound holding every tag type, including an empty list and an
    empty compound.
  - `reports_position_on_error`: `parse("{\"a\": 1,")` throws `ParseException` whose message contains `Line: 1`.
  - `rejects_non_object`: `parse("[1]")` throws.
- [ ] **Step 2:** `./gradlew test --tests noppes.npcs.clone.CloneTextTest` → FAIL (class missing).
- [ ] **Step 3: Implement** `CloneText`.
- [ ] **Step 4:** same command → PASS; then `$L/check.sh` → all green.
- [ ] **Step 5: Commit** "Read and write the 1.12.2 clone text format".

### Task 2: `CloneStore` — files, names, `cleanTags`

**Files:**
- Create: `src/main/java/noppes/npcs/clone/CloneStore.java`
- Test: `src/test/java/noppes/npcs/clone/CloneStoreTest.java`

**Interfaces:**
- Consumes: `CloneText.parse/write` (Task 1).
- Produces:
  - `CloneStore(Path root)`; `static CloneStore of(MinecraftServer server)` (root from Global Constraints).
  - `static String validName(String raw) throws CloneStore.InvalidNameException` (ruling 8; returns the name with
    colour codes stripped).
  - `List<String> list(int tab)` — file names without `.json`, sorted case-insensitively.
  - `Optional<String> resolve(int tab, String arg)` — exact file name, else first case-insensitive match after the
    2d-1 `_`/`%` rules (`CmdNpc.nameMatches`), in `list` order.
  - `CloneFile read(int tab, String name) throws CloneStore.ReadException` with
    `record CloneFile(String name, int tab, CompoundTag data, boolean legacy)` (`legacy` = no `DataVersion`).
  - `void write(int tab, String name, CompoundTag data)` — stamps `DataVersion` (current), atomic `<name>.json_new` →
    `<name>.json` (`Files.move` with `REPLACE_EXISTING`, `ATOMIC_MOVE` where supported).
  - `boolean delete(int tab, String name)`.
  - `static void cleanTags(CompoundTag tag)` — the 1.12.2 list (spec goal 4) plus the port's own position/home keys:
    `Pos`, `Motion`, `Rotation`, `UUID`, `UUIDMost`, `UUIDLeast`, `Riding`, `StartPosNew`, `StartPos`, `HomeDimension`,
    `HomeDimensionId`, `MovingPathNew`; `ItemGiverId` → 0 and `TransporterId` → -1 when present; the same inside
    `TransformRole`/`TransformJob`/`TransformAI`; `id` `customnpcs.` → `customnpcs:`. Check the port's
    `EntityCustomNpc`/`DataAI` save code for the 1.21.11 names of the start-position, path and home keys and list them.

- [ ] **Step 1: Write the failing tests** (`CloneStoreTest`, JUnit `@TempDir`):
  - `write_then_read_round_trips`: write tab 1 `Gate Guard` → file `1/Gate Guard.json` exists, no `.json_new` left,
    `read` returns the data plus `DataVersion`, `legacy` false.
  - `file_without_data_version_is_legacy`: a hand-written `1/Old.json` reads with `legacy` true and is byte-identical
    afterwards.
  - `rejects_names_that_escape_the_root`: `validName` throws for `""`, `"."`, `".."`, `"../x"`, `"a/b"`, `"a\\b"`,
    `"c:x"`, `"a\u0000"`, a 65-char name; accepts `"Bob (2)"` and strips `"§aBob"` to `"Bob"`. No file appears
    outside the temp root after attempting `write` with each rejected name.
  - `list_and_delete`: two clones in tab 2 list sorted; `delete` returns true then false.
  - `case_collision_prefers_exact`: files `Bob.json` and `bob.json` in tab 3 (skip with `Assumptions` if the temp file
    system is case-insensitive): `resolve(3,"bob")` → `bob`, `resolve(3,"BOB")` → first in sorted order,
    `resolve(3,"Bo_b")` → empty.
  - `malformed_file_fails_alone`: tab 4 holds `Good.json` and `Bad.json` (`{"a": `); `read(4,"Bad")` throws
    `ReadException` with message `Clone "Bad" could not be read`; `list(4)` returns both; `read(4,"Good")` works.
  - `clean_tags_drops_position_and_identity`: a compound with every key in the `cleanTags` list comes back without
    them, `TransporterId` -1, `ItemGiverId` 0, and other keys untouched.
- [ ] **Step 2:** run → FAIL. **Step 3: Implement.** **Step 4:** run, then `$L/check.sh` → green.
- [ ] **Step 5: Commit** "Store clones in the 1.12.2 folder layout".

### Task 3: `LegacyCloneUpgrader` — 1.12.2 data to the port's format

**Files:**
- Create: `src/main/java/noppes/npcs/clone/LegacyCloneUpgrader.java`
- Create: `src/main/resources/data/customnpcs/gametest_fixture/clones/legacy_guard.json` *(or under
  `src/test/resources` if the GameTest server can read it from the classpath — choose and note)*: a hand-built 1.12.2
  clone in the exact `NBTJsonUtil` format, from the 1.12.2 `writeEntityToNBT` key set, with: name `Legacy Guard`, a
  skin texture, max health 40, melee strength 7, `MovingState` 1, `WalkingRange` 7, faction 2, an iron sword in
  `Weapons` slot 0 and a diamond helmet in `Armor` slot 0 in 1.12.2 item form (`id`, `Count` byte, `Damage` short),
  one drop in `NpcInv` with a 1.12.2 item, one 1.12.2-only vanilla key of each dropped kind (ruling 2), and one item
  with id `othermod:widget`.
- Modify: `NpcCloneGameTests` (create), `NpcGameTests` (register it).

**Interfaces:**
- Consumes: `CloneStore.CloneFile` (Task 2).
- Produces: `static CompoundTag LegacyCloneUpgrader.upgrade(CompoundTag legacy, String cloneName,
  HolderLookup.Provider registries)` — returns a new tag ready for `EntityType.create(..., TagValueInput...)`; logs
  each dropped key/item once (`CustomNpcs.LOGGER.warn("Clone \"{}\": dropped {}", name, what)`).
  `static CompoundTag CloneStore.CloneFile.entityData(HolderLookup.Provider)` (or a helper in this class): `data` as
  is when native, `upgrade(...)` when legacy.

Approach:
1. Grep the port for every `ItemStack.CODEC` read in `entity/` and `entity/data/` and list the key paths (at least
   `Weapons[]`, `Armor[]`, `NpcInv[].Item`, plus any ranged/projectile item). For each path, run the item compound
   through `DataFixers.getDataFixer().update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, tag), 1343,
   currentVersion)`; drop entries that then fail `ItemStack.CODEC` decoding with the given registries.
2. Compare 1.12.2 `writeToNBT` of each `entity/data` class with the port's load code; write the differences as one
   `Map`/switch in this class with a comment per entry. Record the final mapping table in the task report.
3. Remove the vanilla keys of ruling 2.

- [ ] **Step 1: Write the failing tests** (GameTests in `NpcCloneGameTests`, since item decoding needs registries):
  - `legacy_fixture_loads_into_npc`: read the fixture, `upgrade`, `cleanTags`, create the NPC in the test level:
    name `Legacy Guard`, max health 40, melee strength 7, `MovingState` 1, `WalkingRange` 7, faction 2, main hand iron
    sword, head diamond helmet, drop list has the converted item.
  - `unknown_item_is_dropped_and_logged`: the `othermod:widget` slot is empty after loading and the upgrade reported
    it (expose the dropped list from `upgrade` through an overload returning `record Result(CompoundTag tag,
    List<String> dropped)`; the logging overload calls it).
  - `native_data_is_not_upgraded`: a compound saved from a spawned NPC with `DataVersion` current goes through
    `entityData` unchanged.
- [ ] **Step 2:** `$L/check.sh` → the three fail (missing class). **Step 3: Implement.** **Step 4:** green.
- [ ] **Step 5:** mutation check: skip the item fixer → `legacy_fixture_loads_into_npc` fails; revert; ledger it.
- [ ] **Step 6: Commit** "Upgrade 1.12.2 clone data to the port's NPC format".

### Task 4: `/noppes clone add|del|list`

**Files:**
- Create: `src/main/java/noppes/npcs/command/CmdClone.java`
- Modify: `CommandNoppes` (attach, `HELP` entry `clone: Clone operation (server side)` with `add: Add NPC to clone
  storage`, `del: Remove NPC from clone storage`, `list: List NPCs from clone storage`, `spawn: Spawn cloned NPC`,
  `grid: Spawn multiple cloned NPCs in a grid` — the last two used by Task 5), `NpcCloneGameTests`.

**Interfaces:**
- Consumes: `CloneStore` (Task 2), `CmdNpc.find`, `NpcNameArgument` (2d-1).
- Produces: `CmdClone.build()`; suggestion providers `CmdClone.TABS` (1–9) and `CmdClone.cloneNames(tabArgName)`
  (names in that tab, spaces written `_`, as 2d-1 NPC-name completion).

Semantics: `clone add <npc> <tab> [<cloneName>]` (`<cloneName>` greedy, default the NPC's display name) saves the
nearest match with `saveWithoutId` + `id` + `cleanTags` → reply `Saved "<name>" to tab <tab>`. `del <cloneName> <tab>`
→ `Deleted "<name>" from tab <tab>`, missing → error `Clone "<name>" not found in tab <tab>`. `list <tab>` →
`--- Stored NPCs --- (server side)`, one line per name, `------------------------------------`. Invalid names →
ruling 8 error. A dead NPC (`isKilled()`) cannot be saved → error `Cannot save a dead NPC`.

- [ ] **Step 1: Write the failing GameTests:**
  - `add_saves_nearest_npc`: NPCs `GtAddA` at dx 2 (melee strength 5) and dx 9 (strength 9); `clone add GtAddA 1`
    writes `1/GtAddA.json` whose data has strength 5 and no `Pos`/`UUID`. Delete in finally.
  - `add_with_clone_name_and_list`: `clone add GtAddB 2 Gt Add Bee` then `list 2` messages contain `Gt Add Bee`.
  - `list_shows_saved_clone` (Review Focus 5): assert with `contains` only.
  - `del_removes_and_errors_when_missing`: second `del` gives the error text.
  - `add_rejects_escaping_name`: `clone add GtAddC 1 ../../GtAddC` → ruling 8 error, no file under the world root.
  - `tab_out_of_range_is_an_error`: `clone list 0` and `clone list 10` fail.
  - `clone_needs_gamemaster`: level 0 → fails; `help clone` at gamemaster lists the five subcommands.
- [ ] **Step 2:** run → FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green (incl. the tree-sync test).
- [ ] **Step 5: Commit** "Port /noppes clone add, del and list".

### Task 5: `/noppes clone spawn|grid`

**Files:**
- Modify: `CmdClone`, `NpcCloneGameTests`; `NpcSpawner` only if spawning from a tag needs a shared helper.

**Interfaces:**
- Consumes: `CloneStore.resolve/read`, `CloneFile.entityData` (Task 3), `cleanTags`.
- Produces: `static EntityCustomNpc CmdClone.spawnClone(ServerLevel level, CompoundTag entityData, BlockPos ground,
  @Nullable String newName)` (rulings 5–6; `EntityType.create` from a `TagValueInput` of the data, new UUID, centred,
  yaw 0, start pos `ground`, home dimension = `level`, `COMMAND`).

Semantics: `clone spawn <cloneName> <tab> [<pos>] [<newName>]`, `clone grid <cloneName> <tab> <length> <width>
[<pos>] [<newName>]` (`<newName>` greedy; `%` → space as 2d-1 `create`; length/width `integer(1, 32)`). Without
`<pos>`: `BlockPos.containing(source.getPosition())`. Grid: copy `(x, z)` for x < length, z < width at
`pos.offset(x, 0, z)`, ground per ruling 7. Replies `Spawned "<name>"` and `Spawned <n> copies of "<name>"`. A clone
that cannot be read or created → error `Clone "<name>" could not be read`, nothing spawned.

- [ ] **Step 1: Write the failing GameTests:**
  - `spawn_reproduces_clone`: save `GtSpawnA` (strength 6, faction 2, iron sword) with `add`, discard it, `clone spawn
    GtSpawnA 1 <x y z of dx 4>` → one NPC named `GtSpawnA` at that block centre, strength 6, faction 2, sword, a UUID
    different from the original, start pos that block, home dimension the test level.
  - `spawn_with_new_name`: `clone spawn GtSpawnB 1 ~ ~ ~ Gt%New` → name `Gt New`.
  - `spawn_legacy_fixture`: copy the Task 3 fixture into tab 9 as `GtLegacy`, `clone spawn GtLegacy 9` → name
    `Legacy Guard`, faction 2, iron sword; the fixture file is unchanged afterwards (ruling 3).
  - `spawn_malformed_clone_fails_cleanly` (Review Focus 2): a broken `GtBad.json` → error, no NPC within 8 blocks.
  - `grid_spawns_length_by_width`: `clone grid GtGrid 1 3 2` → exactly 6 NPCs named `GtGrid` within 6 blocks, on
    distinct blocks, all feet on the floor.
  - `grid_finds_ground_on_steps`: a 1-block step under one column → that copy stands on top of it.
  - `grid_rejects_33`: `clone grid GtGrid 1 33 1` fails.
- [ ] **Step 2:** run → FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5: Commit** "Port /noppes clone spawn and grid".

### Task 6: Exit test, porting plan

**Files:**
- Modify: `NpcCloneGameTests`, `docs/PORTING_PLAN.md`.

- [ ] **Step 1: GameTest** `exit_clone_round_trip_keeps_npc`: an NPC set up by 2d-1 commands and `/data merge`
  (name, home, `MovingState:1`, `FactionID:2`, a sword) → `clone add` → `clone spawn` elsewhere → the copy fights a
  survival `TestPlayer` within 200 ticks and wanders (> 1.5 blocks from its start within 600 ticks). Likely a guard:
  mutation-check by skipping `cleanTags`' `StartPos` removal (the copy should then walk back to the original's home)
  or another mutation that the test must catch; ledger it.
- [ ] **Step 2: `docs/PORTING_PLAN.md`:** a **2d-2 ✅** paragraph (what was ported, rulings, the 1.12.2 → 1.21.11
  key mapping from Task 3 in brief, fixed 1.12.2 bugs, review fixes, deferred minors); tick "clones" in the next-slices
  line; add to "Manual runClient checks still owed": `/noppes clone` completes tabs and clone names; a clone copied
  from a real 1.12.2 world spawns with its skin.
- [ ] **Step 3:** `$L/check.sh` green. **Step 4: Commit** "Finish stage 2d-2: clone exit test and porting plan".

### End of slice

- GameTests run 3 times, green each time (known flakes re-run once and noted).
- One fresh Opus reviewer reads the slice diff with the spec, this plan's Review Focus and the ledger rulings; one fix
  wave for Critical/Important findings, each RED → GREEN.
- Final report: rulings made (with cost if wrong), deferred minors, JUnit and GameTest counts, nothing pushed.

**Executor setup:** ledger at `.superpowers/sdd/2026-12-09-stage-2d2-clones/progress.md`; copy `check.sh` from
`.superpowers/sdd/2026-11-16-stage-2d1-noppes-command/` with `L=.superpowers/sdd/2026-12-09-stage-2d2-clones`;
`$L` above is that directory.
