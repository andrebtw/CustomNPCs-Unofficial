# Stage 2d-3: Dialogs and Quests Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** server-side dialogs and quests compatible with the 1.12.2 `customnpcs/dialogs|quests/<category>/<id>.json`
folders, player dialog/quest progress as attachments (imported once from 1.12.2 `playerdata/`), quest progress and
turn-in on the server, and `/noppes dialog|quest`.

**Architecture:** shared helpers move out of `noppes.npcs.clone` into `noppes.npcs.util` (`NpcFiles`, `LegacyItems`).
Package `noppes.npcs.dialog` holds the dialog model, `DialogRegistry` and `PlayerDialogData`; package `noppes.npcs.quest`
holds the quest model, `QuestRegistry`, `PlayerQuestData`, `PlayerQuests` (start/progress/turn-in) and `QuestEvents`
(kill, craft, item poll, login import). Both registries read a `CategoryFolder` (`<root>/<category>/<id>.json`) and keep
each file's full compound, so unknown keys survive a save. `CmdDialog` and `CmdQuest` attach to the 2d-1 tree.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment, Brigadier, DataFixerUpper, data attachments;
JUnit 5; NeoForge GameTests.

**Spec:** `docs/superpowers/specs/2026-12-11-stage-2d3-dialogs-quests-design.md` (read it first: goals, fixed 1.12.2
bugs, non-goals, anti-goals).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`, the files
listed at the top of the spec, plus `util/NBTJsonUtil.java` and `NoppesUtilPlayer.compareItems`.

## Global Constraints

- The 1.12.2 repo is the source of truth; never modify it. Copy code only from it (CC BY-NC 3.0) and the NeoForge MDK.
  No decompiled jars, no CannibalVox code.
- Check every API in `build/moddev/artifacts/neoforge-21.11.48-sources.jar` (extract into the scratchpad), never from
  memory. In particular: `IAttachmentHolder.hasData/getData/setData`, `AttachmentType.builder(...).serialize(MapCodec)`
  and `copyOnDeath`, `PlayerEvent.PlayerLoggedInEvent`, `PlayerEvent.ItemCraftedEvent`, `PlayerTickEvent.Post`,
  `LivingDeathEvent`, `ServerStartingEvent`/`ServerStoppedEvent`, `ItemStack.isSameItemSameComponents`,
  `DataComponents.DAMAGE`, `Player.giveExperiencePoints`, `Attributes.LUCK`, `Commands.performPrefixedCommand`.
- Roots: dialogs `server.getWorldPath(LevelResource.ROOT).resolve("customnpcs/dialogs")`, quests `.../customnpcs/quests`,
  1.12.2 player files `.../customnpcs/playerdata`. Layout `<root>/<category>/<id>.json`, the `CloneText` format.
- 1.12.2 data version **1343**. A file without a top-level int `DataVersion` is 1.12.2 data; loading never rewrites it;
  saving writes the current `DataVersion` atomically (`.json_new`, then move).
- Category names follow 2d-2 ruling 8 (`CloneStore.validName`), but a folder already on disk is accepted as listed (2d-2
  controller ruling). Every path is checked to stay under its root.
- No new NBT keys on the NPC. Files and attachments use the 1.12.2 keys.
- Commands: gamemaster (`Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)`), `Component.literal` English replies,
  literal Brigadier errors, a `HELP` entry in `CommandNoppes`. **A custom Brigadier `ArgumentType` must be registered
  like `NpcNameArgument`, or ops cannot join** (`ClientboundCommandsPacket` throws); `command_tree_can_be_synced_to_clients`
  guards this. This plan adds none; use `IntegerArgumentType`, `StringArgumentType` and `EntityArgument`.
- **`EntityArgument.players()` rejects UUID selectors:** tests address their mock player as `@a[tag=<unique tag>]`.
- **Mock GameTest players are creative** (`makeMockServerPlayerInLevel`). Use `survivalServerPlayer(h)` (make it
  package-visible in `NpcCommandGameTests`) wherever survival matters (XP, item pickup, being hurt).
- **Server-wide state needs its own GameTest environment:** tests that run `dialog reload` or `quest reload` register in
  a separate environment (`customnpcs:story_reload`) so they never run beside other dialog/quest tests.
- **GameTests share one level and one world folder and run in parallel.** Every NPC, player tag, category, dialog and
  quest a test creates is unique to that test (prefix its short name, e.g. `GtKillA`); quests and dialogs are created
  through the registry (which allocates ids) and deleted in `finally`, with their category folder. Fixture imports go
  to a private root `<world>/customnpcs-gt/<test name>/`, deleted in `finally`. List assertions use `contains`, never
  sizes or counts.
- **TDD:** a failing test first, watched failing for the right reason. **A test that passes before the change is a
  guard: mutation-check it and record the mutation and result in the ledger.**
- The suite before this slice is **150 JUnit + 343 GameTests** and must stay green. Known flakes (re-run once and note):
  `spawn_cycle_day_respawns_by_day`, `exit_kill_loot_xp_respawn`, `standing_body_random_look_turns_head`,
  `pausing_wanderer_starts_at_1122_pace`, `exit_ranged_npc_shoots_then_switches_to_melee`,
  `wanderer_outside_range_walks_home`, `flying_wanderer_under_low_ceiling_is_unharmed`, `day_shelter_seeker_finds_shade`,
  `data_merge_moving_state_wanders`.
- New GameTests go in `src/main/java/noppes/npcs/gametest/NpcStoryGameTests.java` (registers `FUNCTIONS`, `LONG`,
  `RELOAD`; arena `NpcCombatGameTests.ARENA`, `NpcCombatGameTests.MAX_TICKS`), registered in
  `NpcGameTests.register`/`registerInstances`. Fixtures in `src/main/resources/data/customnpcs/gametest_fixture/story/`.
- **Shell:** `set -o pipefail` in every piped command; long output to files, read the tail. The gate `$L/check.sh`
  takes several minutes: run it with a 10-minute timeout.
- **Commits:** commit locally after each task; never push. Never run `runClient`; client-visible checks go to
  "Manual runClient checks still owed" in `docs/PORTING_PLAN.md` (Task 10).

## Proposed rulings (for the user's approval)

1. **No `SavedData` for dialogs and quests.** The 1.12.2 folders are the store (copyable, editable, `reload`able, id =
   file name); player progress lives in player attachments (`PlayerDialogData`, `PlayerQuestData`, `copyOnDeath`).
   Cost if wrong: the porting plan's `SavedData` line is not followed; a world backup must include `customnpcs/`.
2. **Lossless files.** The model keeps each file's whole compound and writes back every key it does not interpret
   (availability, mail, sounds, textures, compass, completer NPC...). Cost if wrong: none at runtime; later stages must
   read those keys from the same compound.
3. **1.12.2 files are upgraded in memory, never rewritten by loading** (2d-2 ruling 3); items go through the shared
   DataFixer path; an item that fails is removed and logged with file and path. Saving writes native data.
4. **`Instant` quests are turned in on the server when completed** (1.12.2 asked the client, whose completion screen
   sent the turn-in back). `Npc` quests stay completed until an NPC turn-in exists or an admin runs `quest finish`.
   Cost if wrong: an `Instant` quest with a completion text shows no text until stage 4.
5. **Rewards:** `ALL` and `RANDOM_ONE` as 1.12.2 (drop chance × the 1.12.2 luck curve, `NpcLoot.baseChance`); 
   `ONE_SELECT` gives no item until the choice screen exists (1.12.2 with no choice); money, donat and mail rewards are
   skipped with one log line until 2d-4. XP, faction points (1.12.2 messages, hidden factions silent), the quest command
   (run as the server, gamemaster, at the player's position and level, `@p` = the player) and the next quest work.
6. **Progress sources:** `KILL`/`AREAKILL` on `LivingDeathEvent` (killer = the player, or the owner of a tamed
   killer); `CRAFT` on `ItemCraftedEvent`; `ITEM` by an inventory check every 20 ticks for players with an active
   `ITEM` objective (1.12.2 hooked pickup, toss and `/give` with a 150 ms delay; the poll also covers chests and other
   commands); `DIALOG` from read dialogs, checked when a dialog is read; `LOCATION` and `MANUAL` by
   `quest objective` only (no waypoint block yet).
7. **Kill matching:** the target name matches the entity type id (`minecraft:zombie`), its path (`zombie`), or the
   display name ignoring case; with `TargetPart` a substring of the display name; with `TargetTitle` an NPC's title.
   The 1.12.2 dimension filter is kept: `CompassData.Dimension` -1/0/1 = nether/overworld/end, so a default objective (0)
   counts only in the overworld; below -1 counts anywhere; any other id never matches. Cost if wrong: an imported kill
   quest meant for the nether does not count until its dimension is edited (stage 4).
8. **Item matching** (`compareItems`): same item and components; `IgnoreDamage` ignores only `minecraft:damage`;
   `IgnoreNBT` ignores every component.
9. **1.12.2 player data import:** at a player's first login after this slice, `playerdata/<uuid>/<name>.json` (any
   name, newest file wins) or `playerdata/<uuid>.json` fills `DialogData`, `QuestData` and `FactionData`, each only
   if the player has no such attachment yet; the file is left as is. Active quests whose quest is missing are kept in
   the data but ignored (so a later `reload` that restores the file restores them).
10. **Categories** are identified by folder name (1.12.2 ids were assigned per load). Folders load in sorted order
    (case-insensitive, then natural); on a duplicate id the first wins and the loser is logged (1.12.2: file system order).
11. **Commands:** `dialog read|unread <players> <dialog>`, `dialog reload`, `dialog list [<category>]`;
    `quest start|finish|stop|remove <players> <quest>`, `quest objective <player> <quest> [<objective> [<value>]]`,
    `quest reload`, `quest list [<category>]`. `list` is new (no GUI to see ids). `quest finish` keeps 1.12.2: no rewards,
    no forgetting, the finish time is recorded. `quest start` forces the start (1.12.2 `skipBeAccepted`) and errors when
    the quest is not set up. `objective` keeps 1.12.2 limits (absolute value outside 0..max is an error, `+n`/`-n` is
    clamped, an `ITEM` objective cannot be set) and then checks completion (1.12.2 did not). `dialog show` is not ported.
12. **Player messages** (new quest, progress, completed, finished, faction points) are translatable keys with the
    1.12.2 English text added to `en_us.json`; command replies stay literal English.
13. **Not ported:** dialog opening and options, availability checks, `dialog_gui_settings.dat`, quest log, completion
    and reward screens, NPC turn-in, compass/minimap points, toasts, packets, money and mail, the waypoint block,
    scripting events and API, the default Villager dialogs and Village quest (loading creates no folder), the
    `dialog.dat`/`quests.dat` migration, offline players, the rest of `playerdata/`.

## Review Focus

1. **A malformed or half-converted 1.12.2 file** (truncated JSON, unknown objective `Type` 9, an item from a missing
   mod): the other files load, one error or warning names the file, and an objective with an unknown type is dropped,
   not the quest. Task 4 `malformed_files_fail_alone` (JUnit) and `legacy_items_upgraded_and_logged` (GameTest); Task 3
   `unknown_objective_type_is_dropped`.
2. **Double counting:** a kill by a player with two active quests that both want zombies counts once in each; an
   `AREAKILL` counts once for the killer and once for each player in range, never twice. Task 7
   `area_kill_counts_once_per_player`.
3. **Quest deleted or reloaded away under an active player:** `quest objective`, the item poll and the kill hook skip it
   without errors; `quest remove` still clears it. Task 6 `missing_quest_is_ignored`.
4. **Repeat timers across the boundary:** a `MCDAILY` quest finished at game time t is refused at t+23999 and accepted
   at t+24000; `RLDAILY` uses wall-clock millis. Task 6 `repeat_timers` (JUnit on `PlayerQuests.canAccept` with explicit
   clocks).
5. **A returning 1.12.2 player who logs in twice:** the second login imports nothing and keeps progress made since.
   Task 10 `import_runs_once`.

---

### Task 1: Shared file and item helpers

**Files:**
- Create: `src/main/java/noppes/npcs/util/NpcFiles.java`, `src/main/java/noppes/npcs/util/LegacyItems.java`
- Modify: `clone/CloneStore.java`, `clone/LegacyCloneUpgrader.java` (use them; behaviour unchanged)
- Test: `src/test/java/noppes/npcs/util/NpcFilesTest.java`

**Interfaces:**
- Produces:
  - `static void NpcFiles.writeAtomic(Path file, String text) throws IOException` (the `CloneStore.write` code: write
    `<file>_new`, move with `REPLACE_EXISTING` + `ATOMIC_MOVE` where supported).
  - `static Optional<Path> NpcFiles.child(Path dir, String name)` (the `CloneStore.file` checks: empty, `/`, `\`, NUL,
    normalize, must be a direct child).
  - `static List<String> NpcFiles.sortedNames(Path dir, Predicate<Path> filter)` (case-insensitive, natural tiebreak;
    empty when `dir` is missing).
  - `final class LegacyItems` with `LegacyItems(HolderLookup.Provider)`, `void fixList(ListTag list, String where,
    List<String> dropped)` and `Optional<CompoundTag> fix(CompoundTag item)` (the former `LegacyCloneUpgrader.ItemFixer`,
    `isEmptyStack` included), and `static final int LEGACY_DATA_VERSION = 1343` (the clone constant refers to it).

- [ ] **Step 1: Write the failing tests** (`NpcFilesTest`, `@TempDir`): `write_atomic_replaces_and_leaves_no_temp`
  (two writes, content is the second, no `*_new`); `child_rejects_escapes` (`""`, `".."`, `"a/b"`, `"a\\b"`, `"a\u0000"`
  → empty; `"Bob.json"` → `dir/Bob.json`); `sorted_names_case_then_natural` (`b`, `Bob`, `bob`, `a` → `a, b, Bob, bob`).
- [ ] **Step 2:** `./gradlew test --tests noppes.npcs.util.NpcFilesTest` → FAIL (class missing).
- [ ] **Step 3: Implement** both classes; switch `CloneStore` and `LegacyCloneUpgrader` to them.
- [ ] **Step 4:** test → PASS; `$L/check.sh` → green. The clone GameTests are the guard for `LegacyItems`: mutation
  (make `fix` return empty) must fail `legacy_fixture_loads_into_npc`; revert; ledger it.
- [ ] **Step 5: Commit** "Share atomic file writes and the 1.12.2 item fixer".

### Task 2: Dialog model

**Files:**
- Create: `src/main/java/noppes/npcs/dialog/{Dialog,DialogOption,DialogCategory}.java`
- Test: `src/test/java/noppes/npcs/dialog/DialogTest.java`

**Interfaces:**
- Produces:
  - `Dialog`: `int id`, `String category`, and accessors over its compound for `DialogTitle`, `DialogText`,
    `DialogQuest` (default -1), `DialogCommand`, `Options` → `SortedMap<Integer, DialogOption>` (by `OptionSlot`);
    `static Dialog load(int id, String category, CompoundTag file)`; `CompoundTag save()` (the kept compound with the
    edited fields written back; no `DialogId` key in the file, as 1.12.2 `saveToPartial`).
  - `DialogOption`: `title` (`Title`, default `Talk`), `color` (`DialogColor`, 0 → `0xE0E0E0`), `command`,
    `int type` (`OptionType`; copy the values from 1.12.2 `api/constants/OptionType.java`, do not guess them),
    `List<Integer> dialogIds` (from `Dialogs[].DialogId`, or the old single `Dialog` int).
  - `DialogCategory(String name)` with `SortedMap<Integer, Dialog> dialogs()`.

- [ ] **Step 1: Write the failing tests** (`DialogTest`):
  - `loads_1122_keys`: a compound written by hand from 1.12.2 `saveToPartial` (title, text, quest 7, command, two options
    in slots 0 and 3) loads those values; option slot 3 has type 1.
  - `unknown_keys_survive_save`: a compound with `AvailabilityDayTime`, `DialogMail{...}`, `DialogSound`,
    `StartedNpcData[...]` and a changed title saves with the new title and every other key `equals` the input.
  - `old_single_dialog_option_key`: option `{Dialog: 5}` → `dialogIds == [5]`; saving writes `Dialogs: [{DialogId: 5}]`
    and no `Dialog` key.
  - `zero_option_colour_defaults`: `DialogColor: 0` → `0xE0E0E0`.
- [ ] **Step 2:** run → FAIL. **Step 3: Implement.** **Step 4:** PASS, `$L/check.sh` green.
- [ ] **Step 5: Commit** "Port the dialog data model".

### Task 3: Quest model

**Files:**
- Create: `src/main/java/noppes/npcs/quest/{Quest,QuestObjective,QuestCategory}.java`
- Test: `src/test/java/noppes/npcs/quest/QuestTest.java`

**Interfaces:**
- Consumes: `noppes.npcs.constants.EnumQuestTask/EnumQuestRepeat/EnumQuestCompletion/EnumRewardType` (exist).
- Produces:
  - `Quest`: `int id`, `String category`, accessors for `Title`, `Text`, `CompleteText`, `QuestCommand`, `NextQuestId`,
    `RewardExp`, `QuestCompletion`, `QuestRepeat`, `RewardType`, `RewardMoney`, `RewardDonat`, `QuestLevel`, `Step`
    (`abs % 3`), `ForgetDialogues`, `ForgetQuests`, `QuestFactionPoints` → `List<FactionReward(int factionId, int
    points, boolean decrease)>` (both 1.12.2 `FactionOptions` formats), `List<QuestObjective> objectives()`,
    `List<CompoundTag> rewardTags()` (`Rewards` list of `DropSet` compounds; the old `Rewards{NpcMiscInv}` form becomes
    `DropSet` compounds with chance 100 and amount = count, as 1.12.2 `loadPartial`);
    `static Quest load(int id, String category, CompoundTag file)`; `CompoundTag save()`;
    `boolean isSetUp(IntPredicate dialogExists)`.
  - `QuestObjective`: `EnumQuestTask type`, `int index`, `int maxProgress` (1 for `DIALOG`/`LOCATION`), `int targetId`,
    `String targetName`, `boolean targetPart`, `targetTitle`, `int range` (AREAKILL), `CompoundTag itemTag` (raw, may
    be empty), `leaveItem`, `ignoreDamage`, `ignoreNbt`, `int dimension` (`CompassData.Dimension`/`DimensionID`,
    default 0); the full task compound is kept for save.
  - `QuestCategory(String name)` with `SortedMap<Integer, Quest> quests()`.

1.12.2 `QuestInterface.fix` rules apply on load: at most 9 objectives, `maxProgress` ≥ 1, `AREAKILL` range < 3 → 3 and
> 32 → 24 (1.12.2, kept), objective `index` = position.

- [ ] **Step 1: Write the failing tests** (`QuestTest`):
  - `loads_tasks_format`: a hand-written 1.12.2 `savePartial` compound with a KILL task (`TargetName` `zombie`,
    `Progress` 3), an ITEM task (`Item{id:"minecraft:log",Count:5b,Damage:0s}`, `LeaveItem` true), `Step` 4 (→ 1),
    `QuestRepeat` 2, `NextQuestId` 9, `RewardExp` 15, `QuestFactionPoints{FactionOptions:[{FactionID:2,Points:10,
    IsDecrease:0b}]}` loads to those values.
  - `loads_old_type_formats`: `Type 2` + `QuestDialogs[{Slot:"Zombie",Value:4}]` → one KILL objective `Zombie` max 4;
    `Type 1` + `QuestDialogs[{Slot:0,Value:12}]` → DIALOG target 12; `Type 3` + `QuestLocation`/`QuestLocation2` → two
    LOCATION; `Type 5` + `QuestManual[{Slot:"Talk",Value:2}]` → MANUAL max 2; old faction keys `OptionFactions1`,
    `OptionFaction1Points`, `DecreaseFaction1Points` → one reward. (Check `NBTTags.getIntegerIntegerMap` and
    `getStringIntegerMap` for the exact entry keys.)
  - `old_reward_inventory_becomes_dropsets`: `Rewards{NpcMiscInv:[{Slot:0b,id:...,Count:3b}]}` → one reward compound
    with `Chance` 100 and amount 3..3 (use the port's `DropSet` save keys).
  - `fix_rules`: 11 tasks → 9; `Progress` 0 → 1; AREAKILL `Range` 1 → 3, 40 → 24.
  - `unknown_objective_type_is_dropped` (Review Focus 1): a task with `Type` 9 is removed and reported through
    `List<String> loadWarnings()`; the other tasks keep their order and indexes are renumbered.
  - `unknown_keys_survive_save` (as Task 2, with `QuestMail`, `CompleterNpc` keys, `QuestIcon`, a task's `CompassData`).
  - `set_up_rules`: no objectives → false; ITEM with empty item → false; DIALOG target 4 with `dialogExists` false → false.
- [ ] **Step 2:** run → FAIL. **Step 3: Implement.** **Step 4:** PASS, `$L/check.sh` green.
- [ ] **Step 5: Commit** "Port the quest data model".

### Task 4: Category folders and registries

**Files:**
- Create: `src/main/java/noppes/npcs/util/CategoryFolder.java`, `dialog/DialogRegistry.java`,
  `quest/QuestRegistry.java`, `quest/StoryUpgrader.java`
- Create fixture: `src/main/resources/data/customnpcs/gametest_fixture/story/dialogs/Legacy Talk/{1,2}.json`,
  `.../story/quests/Legacy Jobs/{1,2,3}.json` (hand-built in the `NBTJsonUtil` format from the 1.12.2 save code):
  dialog 1 "Hello" with an option to dialog 2 and an availability `NpcMiscInv` with a 1.12.2 item; dialog 2 gives quest
  1; quest 1 KILL `zombie` ×2, `Instant`, `RewardType` 0, one reward `minecraft:bread` (1.12.2 item), RewardExp 10,
  `NextQuestId` 2; quest 2 ITEM `minecraft:log` (1.12.2 id, upgrades to oak) ×3 `LeaveItem` true, `Npc` completion,
  `QuestMail{MailItems:[one item]}`; quest 3 old `Type 1` DIALOG 1 with an `othermod:widget` reward.
- Modify: `CustomNpcs.java` (load on `ServerStartingEvent`, drop on `ServerStoppedEvent`), `NpcStoryGameTests` (create),
  `NpcGameTests` (register it).
- Test: `src/test/java/noppes/npcs/quest/QuestRegistryTest.java`

**Interfaces:**
- Consumes: `NpcFiles`, `LegacyItems` (Task 1), `CloneText`, `CloneStore.validName`, models (Tasks 2-3).
- Produces:
  - `CategoryFolder(Path root)`: `List<String> categories()`, `List<Integer> ids(String category)` (`<int>.json` only;
    other files ignored), `Entry read(String category, int id) throws ReadException` with `record Entry(String category,
    int id, CompoundTag data, boolean legacy)`, `void write(String category, int id, CompoundTag data)` (stamps
    `DataVersion`), `boolean delete(String category, int id)`, `boolean deleteCategory(String category)`.
  - `StoryUpgrader.upgradeDialog(CompoundTag, HolderLookup.Provider) → LegacyCloneUpgrader.Result` and
    `upgradeQuest(...)`: item paths `Tasks[].Item`, `Rewards[].Item`, `Rewards.NpcMiscInv[]`, `QuestMail.MailItems[]`,
    `DialogMail.MailItems[]`, root `NpcMiscInv[]`, `Options[].Option.Dialogs[].NpcMiscInv[]` (confirm each in 1.12.2
    `Availability.save`, `PlayerMail.save`, `DropSet.save`, `QuestObjective.getNBT` and record the final list in the
    task report).
  - `DialogRegistry(Path root)` / `QuestRegistry(Path root)`: `void load(HolderLookup.Provider)` (clear, read every
    category in `CategoryFolder` order, upgrade legacy entries, log `"<kind> <category>/<id>: dropped <what>"` per item,
    first id wins on duplicates with an error naming both categories, a malformed file logs
    `"Could not read <kind> <category>/<id>"` and is skipped); `@Nullable get(int id)`; `Collection<...> all()`;
    `List<String> categories()`; `Dialog save(String category, Dialog d)` / `Quest save(String category, Quest q)`
    (id < 0 → `max id + 1`; writes native file); `boolean delete(int id)`; `boolean deleteCategory(String)`;
    `QuestRegistry.byTitle(String)` (ignoring case, lowest id first); `boolean exists(int id)`.
  - `static DialogRegistry DialogRegistry.get(MinecraftServer)` and `QuestRegistry.get(MinecraftServer)`: one instance
    per running server at the roots in Global Constraints, loaded with `server.registryAccess()` on first use or on
    `ServerStartingEvent`, cleared on `ServerStoppedEvent`.

- [ ] **Step 1: Write the failing tests.**
  JUnit `QuestRegistryTest` (`@TempDir`, no items, `RegistryAccess.EMPTY`):
  - `loads_categories_and_ids`: `A/1.json`, `A/2.json`, `B/5.json` → `get(5).category == "B"`, `categories()` contains
    `A` and `B`; `notes.txt` and `x.json` in `A` are ignored.
  - `duplicate_id_first_sorted_wins`: `b/3.json` (title `B`) and `a/3.json` (title `A`) → `get(3).title == "A"`.
  - `malformed_files_fail_alone` (Review Focus 1): `A/1.json` = `{"Title": ` and `A/2.json` valid → `get(2)` present,
    `get(1)` null.
  - `save_allocates_next_id_and_writes_native`: after loading ids 1 and 5, saving a new quest gets id 6 and `A/6.json`
    has `DataVersion`; a loaded 1.12.2 file is byte-identical after `load`.
  - `loading_creates_no_folder`: a missing root stays missing after `load`.
  GameTests (`NpcStoryGameTests`, fixture copied to a private root, deleted in `finally`):
  - `legacy_items_upgraded_and_logged`: quest 2's objective item decodes as `minecraft:oak_log` ×3; quest 1's reward
    is bread; quest 3's `othermod:widget` reward is gone and reported; dialog 1's availability item was upgraded in place.
  - `legacy_cross_references_intact`: dialog 2 `quest == 1`, dialog 1 option 0 → dialog 2, quest 1 next → 2, quest 3
    objective 0 is DIALOG 1.
  - `registry_loads_on_server_start`: `QuestRegistry.get(server)` is non-null and its root is the world's
    `customnpcs/quests`.
- [ ] **Step 2:** run → FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: skip the `Tasks[].Item` path → `legacy_items_upgraded_and_logged` fails; revert; ledger.
- [ ] **Step 6: Commit** "Load dialogs and quests from the 1.12.2 folders".

### Task 5: Player dialog and quest data

**Files:**
- Create: `dialog/PlayerDialogData.java`, `quest/PlayerQuestData.java`
- Modify: `registry/NpcAttachments.java` (`DIALOG_DATA`, `QUEST_DATA`, both `copyOnDeath`)
- Test: `src/test/java/noppes/npcs/quest/PlayerQuestDataTest.java`

**Interfaces:**
- Produces:
  - `PlayerDialogData`: `MapCodec CODEC` on `DialogData: [{Dialog:int, OptionRead:int[]}]`; `boolean has(int)`,
    `void read(int)`, `boolean unread(int)`, `void option(int dialog, int option)`, `Set<Integer> readIds()`.
  - `PlayerQuestData`: `MapCodec CODEC` on `QuestData: {ActiveQuests: [{Quest:int, QuestCompleted:bool, StartIn:long,
    ExtraData:{...}}], CompletedQuests: [{Quest:int, Date:long}]}` (1.12.2 also accepted the two lists at the top level;
    the importer handles that, the codec writes the nested form); `Map<Integer, ActiveQuest> active()`, `boolean
    isFinished(int)`, `OptionalLong finishedAt(int)`, `void markFinished(int, long)`, `boolean removeFinished(int)`,
    `void clear()`.
  - `ActiveQuest`: `boolean completed`, `long startedAt`, `CompoundTag extra` (1.12.2 `ExtraData`, kept whole);
    `int count(int objectiveIndex)` / `void setCount(int index, String target, int value)` over `Targets[{Slot, Value,
    ObjectPos}]`, `int crafted(int index)` / `setCrafted(int index, CompoundTag item, int value)` over `Crafts`,
    `boolean found(int index)` / `setFound(int index, String location, boolean)` over `Locations`.

- [ ] **Step 1: Write the failing tests** (`PlayerQuestDataTest`): `dialog_data_round_trips` (codec encode/decode with
  `NbtOps`, 3 dialogs with options); `quest_data_round_trips` (one active with `Targets`, `Crafts`, `Locations` and an
  unknown `ExtraData` key, one finished); `counts_by_objective_index` (two `Targets` entries for indexes 0 and 2: counts
  2 and 5, index 1 → 0; `setCount(1, "skeleton", 3)` adds an entry; `setCount(0, ...)` updates in place).
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** PASS, `$L/check.sh` green.
- [ ] **Step 5: Commit** "Store player dialog and quest progress as attachments".

### Task 6: Quest rules — start, progress, completion, turn-in

**Files:**
- Create: `quest/PlayerQuests.java`
- Modify: `src/main/resources/assets/customnpcs/lang/en_us.json` (keys below), `src/test/java/noppes/npcs/util/LangTest.java`,
  `NpcStoryGameTests`
- Test: `src/test/java/noppes/npcs/quest/PlayerQuestsTest.java`

**Interfaces:**
- Consumes: Tasks 3-5; `FactionRegistry`, `PlayerFactionPoints`, `DropSet` (load from a reward compound),
  `NpcLoot.baseChance/passes`.
- Produces (all on the server thread):
  - `static boolean canAccept(PlayerQuestData data, Quest q, long gameTime, long wallMillis)` (pure, Review Focus 4).
  - `static StartResult start(ServerPlayer p, Quest q, boolean force)` with `enum StartResult {STARTED, NOT_SET_UP,
    REFUSED}`; sends `quest.newquest` and checks completion once (an `ITEM` quest may already be done).
  - `static int progress(ServerPlayer p, Quest q, QuestObjective o)` (1.12.2 `getProgress`; ITEM counts matching
    inventory items, capped at max).
  - `static void setProgress(ServerPlayer p, Quest q, QuestObjective o, int value) throws IllegalArgumentException`
    (1.12.2 `setProgress` limits and messages, then `checkCompletion`).
  - `static boolean isComplete(ServerPlayer p, Quest q)` (by `Step`); `static void checkCompletion(ServerPlayer p,
    int questId)` (marks completed, sends `quest.completed`, turns in `Instant` quests); `static void turnIn(ServerPlayer
    p, Quest q)` (rulings 4-5, order as 1.12.2 `SPacketQuestCompletionCheck`, sends `quest.finished`);
  - `static void finish(ServerPlayer p, Quest q, boolean forget)` (1.12.2 `setQuestFinished` when `forget`, else
    `PlayerQuestData.markFinished` with overworld game time, or wall-clock millis for `RLDAILY`/`RLWEEKLY`);
    `static boolean stop(ServerPlayer, int)`; `static boolean remove(ServerPlayer, int)`;
  - `static boolean compareItems(ItemStack want, ItemStack have, boolean ignoreDamage, boolean ignoreNbt)` (ruling 8).
  - Lang keys (1.12.2 `en_us.lang` text, `§` codes kept): `quest.newquest`, `quest.completed`, `quest.finished`,
    `quest.message.kill.0/1`, `quest.message.craft.0/1`, `quest.message.manual.0/1`, `quest.message.location.0/1`,
    `faction.increasepoints`, `faction.decreasepoints`.

- [ ] **Step 1: Write the failing tests.**
  JUnit `PlayerQuestsTest`:
  - `repeat_timers` (Review Focus 4): finished at game time 1000 / millis 5000: `NONE` never; `REPEATABLE` always;
    `MCDAILY` false at 24999, true at 25000; `MCWEEKLY` at 169000; `RLDAILY` at 5000+86400000; `RLWEEKLY` at
    5000+604800000; an active quest is never acceptable.
  - `compare_items_rules`: damaged sword vs new: false, true with `ignoreDamage`; renamed vs plain: false, true with
    `ignoreNbt`; different items: always false. (Build stacks without registries if possible; else move to GameTest.)
  `LangTest.questMessagesExist` checks every key above.
  GameTests (survival player, unique tag; quests saved into the server registry under category `Gt<Name>`, deleted in
  `finally`):
  - `start_refuses_unset_quest`: a quest with no objectives → `NOT_SET_UP`, nothing active.
  - `instant_kill_quest_turns_in`: KILL `minecraft:zombie` ×1, `Instant`, `RewardType` ALL, reward 2 bread chance 100,
    `RewardExp` 10, faction 1 +25, command `tag @p add GtInstantDone`, next quest = a second set-up quest; after
    `setProgress(…, 1)`: quest finished, 2 bread in the inventory, XP total 10, faction 1 points = default + 25, the
    player has tag `GtInstantDone`, the next quest is active.
  - `npc_quest_stays_completed`: same with `Npc` completion → active and completed, no rewards.
  - `item_quest_takes_items_with_leave_item`: ITEM dirt ×3 `LeaveItem` true, `Instant`; give 5 dirt, `checkCompletion`
    → 2 dirt left; with `LeaveItem` false → 5 left.
  - `step_rules`: two MANUAL objectives: `Step` 1 → setting objective 1 first does not complete; `Step` 2 → objective 1
    alone completes.
  - `repeatable_finish_forgets`: `REPEATABLE` quest with `ForgetDialogues [GtD]` and a DIALOG objective: after turn-in
    neither dialog is read.
  - `one_select_gives_no_item` and `random_one_gives_one`: two rewards, chance 100.
  - `missing_quest_is_ignored` (Review Focus 3): an active entry for an id not in the registry: `checkCompletion` and
    `progress` lookups do nothing and throw nothing; `remove` returns true.
- [ ] **Step 2:** run → FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: turn in `Npc` quests too → `npc_quest_stays_completed` fails; revert; ledger.
- [ ] **Step 6: Commit** "Run quests on the server: start, progress, completion, turn-in".

### Task 7: Progress from the world

**Files:**
- Create: `quest/QuestEvents.java` (registered on `NeoForge.EVENT_BUS` in `CustomNpcs`)
- Modify: `NpcStoryGameTests`

**Interfaces:**
- Consumes: `PlayerQuests` (Task 6).
- Produces: `static void onDeath(LivingDeathEvent)`, `onCraft(PlayerEvent.ItemCraftedEvent)`,
  `onPlayerTick(PlayerTickEvent.Post)` (every 20 ticks, only with an active ITEM objective),
  `static void countKill(ServerPlayer killer, LivingEntity victim)` (rulings 6-7, `AREAKILL` fan-out),
  `static boolean killMatches(QuestObjective o, LivingEntity victim, ResourceKey<Level> where)`.

- [ ] **Step 1: Write the failing GameTests:**
  - `kill_counts_toward_quest`: survival player with KILL `minecraft:zombie` ×2; kill a zombie with
    `hurtServer(level, damageSources().playerAttack(player), 1000)` → count 1, message `quest.message.kill.0` sent;
    second kill completes and turns in.
  - `kill_matches_by_name_and_title`: objectives `zombie`, `Zombie` and (TargetTitle) `GtTitleGuard` each count the
    matching kill; `skeleton` does not.
  - `kill_outside_dimension_does_not_count`: objective `Dimension` -1 (nether) and a kill in the test level (overworld)
    → 0.
  - `area_kill_counts_once_per_player` (Review Focus 2): two survival players 5 blocks apart both on an AREAKILL quest
    with `Range` 10, plus a KILL quest on the killer for the same target: one kill → AREAKILL 1 for each, KILL 1 for the
    killer; a third player 20 blocks away → 0.
  - `tamed_wolf_kill_counts_for_owner`: a wolf tamed by the player kills the zombie → counts.
  - `craft_counts_toward_quest`: post `ItemCraftedEvent` for 4 sticks on a CRAFT sticks ×4 quest → completes.
  - `item_poll_completes_item_quest`: ITEM dirt ×3 `Instant`; put 3 dirt into the inventory directly; within 40 ticks
    the quest is finished.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: drop the `AREAKILL` "not the killer" check → `area_kill_counts_once_per_player` fails;
  revert; ledger.
- [ ] **Step 6: Commit** "Count quest kills, crafts and items".

### Task 8: `/noppes dialog`

**Files:**
- Create: `command/CmdDialog.java`
- Modify: `CommandNoppes` (attach; `HELP` entry `dialog: Dialog operations` with `read: force read`, `unread: force
  unread dialog`, `reload: reload dialogs from disk`, `list: list dialogs`), `NpcStoryGameTests`.

**Interfaces:**
- Consumes: `DialogRegistry`, `PlayerDialogData`, `PlayerQuests.checkCompletion`.
- Produces: `CmdDialog.build()`.

Semantics: `dialog read <players> <dialog>` (int, must exist → else `Unknown dialog id: <id>`) marks read, runs every
active quest's completion check for the player, replies `Player "<name>" read dialog <id>` per player;
`unread` → `Player "<name>" unread dialog <id>`; `reload` → `Loaded <n> dialogs in <c> categories`;
`list` → `--- Dialogs ---`, one line `<id>: <category>/<title>` per dialog sorted by id, then
`------------------------------------`; `list <category>` filters (unknown → `Unknown dialog category "<c>"`).

- [ ] **Step 1: Write the failing GameTests:** `dialog_read_and_unread` (tag-selected survival player, dialog saved in
  category `GtDialogA`); `dialog_read_completes_dialog_quest` (DIALOG objective + `Instant` → finished after `read`);
  `dialog_unknown_id_is_an_error`; `dialog_list_shows_dialog` (`contains` `<id>: GtDialogB/<title>`);
  `dialog_needs_gamemaster` (level 0 fails; `help dialog` lists the four); in `RELOAD`: `dialog_reload_reads_new_file`
  (write a native file with a free id into category `GtReloadD`, `reload`, `get(id)` present).
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green, incl. `command_tree_can_be_synced_to_clients`.
- [ ] **Step 5: Commit** "Port /noppes dialog".

### Task 9: `/noppes quest`

**Files:**
- Create: `command/CmdQuest.java`
- Modify: `CommandNoppes` (`HELP` entry `quest: Quest operations` with `start: Start a quest`, `finish: Finish a quest`,
  `stop: Stop a started quest`, `remove: Removes a quest from finished and active quests`, `objective: get/set
  objectives for quests progress`, `reload: reload quests from disk`, `list: list quests`), `NpcStoryGameTests`.

**Interfaces:**
- Consumes: `QuestRegistry` (`get`, `byTitle`), `PlayerQuests` (Task 6).
- Produces: `CmdQuest.build()`.

Semantics (`<quest>` = `StringArgumentType.string()`, id first then title; suggestions: ids and titles, escaped):
unknown → `Unknown Quest ID "<arg>"`. `start` → per player `Player "<name>" started the quest ID: <id>`;
`NOT_SET_UP` → error `Quest <id> is not set up`. `finish` → `Player "<name>" finished the quest ID: <id>`. `stop` →
`Player "<name>" stopped the quest ID: <id>` (not active → `... does not have quest ID: <id> active`, no error).
`remove` → `Player "<name>" has quest ID: <id> removed`. `objective <player>` (`EntityArgument.player()`): not active →
error `Player doesnt have quest active ID:<id>` (1.12.2 text); no index → one line per objective
`<i>: <TYPE> <target> <progress>/<max>`; index out of range → `Invalid objective number was given ( 0<><n-1>)`;
value is a word: `+n`/`-n` relative (clamped), else absolute (outside 0..max → `Progress has to be between 0 and
<max>`), not a number → `Value must be an integer. (<v>)`; ITEM → `Cant set the progress of ItemTask`; reply the new
line. `reload` → `Loaded <n> quests in <c> categories`. `list` as `dialog list` with `--- Quests ---`.

- [ ] **Step 1: Write the failing GameTests:** `quest_start_by_id_and_title`; `quest_start_unset_is_an_error`;
  `quest_finish_records_without_rewards` (finished, no bread); `quest_stop_and_remove`; `quest_objective_lists_and_sets`
  (KILL ×3: list shows `0: KILL minecraft:zombie 0/3`; `+2` → 2; `-5` → 0; `4` → error; `3` → quest finished);
  `quest_objective_item_is_an_error`; `quest_unknown_is_an_error`; `quest_list_shows_quest` (`contains`);
  `quest_needs_gamemaster`; in `RELOAD`: `quest_reload_reads_new_file`.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5: Commit** "Port /noppes quest".

### Task 10: 1.12.2 player import, exit test, porting plan

**Files:**
- Create: `quest/LegacyPlayerImport.java`; fixture `.../story/playerdata/<fixed uuid>/LegacyPlayer.json` (DialogData
  reads 1 and 2; QuestData: quest 1 active with `Targets[{Slot:"zombie",Value:1,ObjectPos:0}]`, quest 3 finished at
  Date 1234; FactionData faction 1 = 1500; plus a `BankData` key to show it is ignored).
- Modify: `QuestEvents` (`PlayerLoggedInEvent`), `NpcStoryGameTests`, `docs/PORTING_PLAN.md`.

**Interfaces:**
- Produces: `static boolean LegacyPlayerImport.importIfNew(ServerPlayer p, Path playerdataRoot)` (ruling 9; returns
  whether anything was imported; `ExtraData.Crafts[].Item` upgraded through `LegacyItems`).

- [ ] **Step 1: Write the failing GameTests:**
  - `import_fills_attachments`: a player whose UUID matches the fixture folder (copied into a private root) → dialogs 1
    and 2 read, quest 1 active with count 1, quest 3 finished at 1234, faction 1 = 1500; the file is byte-identical.
  - `import_runs_once` (Review Focus 5): import, then `setCount(0, "zombie", 2)`, import again → returns false, count 2.
  - `import_skips_existing_faction_points`: a player with faction points set before import keeps them.
  - `LONG` `exit_legacy_world_quest_completes`: fixture dialogs, quests and player copied into a private root and loaded
    into private registries; the imported player (survival) has quest 1 with 1 of 2 zombies; one more kill completes it
    → bread in the inventory, 10 XP, quest 2 (next) active; quest 2 is `Npc` and stays active after 3 oak logs are given
    (completed, not turned in). Likely a guard over Tasks 4-7: mutation (do not upgrade `Rewards[].Item`) must fail it;
    ledger.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5: `docs/PORTING_PLAN.md`:** a **2d-3 ✅** paragraph (ported parts, the approved rulings, item paths from
  Task 4, fixed 1.12.2 bugs, review fixes, deferred minors, test counts); tick dialogs and quests in "Next slices"; add to
  "Manual runClient checks still owed": the new-quest, progress, completed and finished chat lines show translated with
  their colours; `/noppes quest` completes quest ids and titles; a 1.12.2 world's `customnpcs/` copied in shows its
  quests in `/noppes quest list` and a returning player keeps their progress.
- [ ] **Step 6:** `$L/check.sh` green. **Step 7: Commit** "Finish stage 2d-3: 1.12.2 player import, exit test and
  porting plan".

### End of slice

- GameTests run 3 times, green each time (known flakes re-run once and noted).
- One fresh Opus reviewer reads the slice diff with the spec, this plan's Review Focus and the ledger rulings; one fix
  wave for Critical/Important findings, each RED → GREEN.
- Final report: rulings made (with cost if wrong), deferred minors, JUnit and GameTest counts, nothing pushed.

**Executor setup:** ledger at `.superpowers/sdd/2026-12-11-stage-2d3-dialogs-quests/progress.md`; copy `check.sh` from
`.superpowers/sdd/2026-12-09-stage-2d2-clones/` and change its `L=` line to
`L=.superpowers/sdd/2026-12-11-stage-2d3-dialogs-quests`; `$L` above is that directory. Copy and update
`global-constraints.md`, `implementer-rules.md` and `reviewer-rules.md` from the 2d-2 ledger. Execution is
subagent-driven with no check-ins between tasks, 3 full gate runs at the end, one final Opus review, one fix wave.
