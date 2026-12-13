# Stage 2d-5: Items and Blocks Without Screens Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** the server behaviour of the 1.12.2 waypoint, border and redstone blocks, soulstones, pather, mob cloner and
teleporter; the mailbox, carpentry bench, mounter and scripter registered without behaviour; `Availability`; 1.12.2
item tags upgraded to data components; LOCATION quest objectives completed by waypoints.

**Architecture:** `noppes.npcs.registry.NpcBlocks` (blocks, block items, block entity types) and `NpcItems` (items,
`NpcComponents` for the three data components); `noppes.npcs.blocks` (block classes), `noppes.npcs.blocks.entity`
(`WaypointBlockEntity`, `BorderBlockEntity`, `RedstoneBlockEntity`, server tickers); `noppes.npcs.items` (one class
per item); `noppes.npcs.availability.Availability` (lossless over its compound, evaluated per player). Block settings
come from `/data merge block` on the 1.12.2 keys; item state from components. `LegacyItems.fix` gains one post-fix
hook that turns 1.12.2 tags of these items into components, so every existing import path carries them.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment, DataFixerUpper, data components, block
entities; JUnit 5; NeoForge GameTests.

**Spec:** `docs/superpowers/specs/2026-12-13-stage-2d5-items-blocks-design.md` (read it first: goals, the "testable
without the GUI" list, fixed 1.12.2 bugs, non-goals, anti-goals).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`, the files
listed at the top of the spec. Assets: `/home/andre/Documents/CustomNPCs-Unofficial/src/main/resources/assets/customnpcs/`.

## Global Constraints

- The 1.12.2 repo is the source of truth; never modify it. Copy code only from it (CC BY-NC 3.0) and the NeoForge MDK.
  No decompiled jars, no CannibalVox code.
- **Check every API in `build/moddev/artifacts/neoforge-21.11.48-sources.jar`** (extract into the scratchpad), never
  from memory. In particular: `DataComponentType.builder().persistent(Codec).networkSynchronized(StreamCodec)` (a
  component without a stream codec is not synced: tooltips need it), `DeferredRegister.DataComponents`,
  `BlockEntityType` construction, `EntityBlock.newBlockEntity/getTicker`, `BaseEntityBlock.codec()`,
  `BlockEntity.loadAdditional(ValueInput)/saveAdditional(ValueOutput)`, `Block.isSignalSource/getSignal/getDirectSignal`,
  `Level.updateNeighborsAt`, `Block.setPlacedBy`, `IItemExtension.onEntitySwing(ItemStack, LivingEntity,
  InteractionHand)` (called from `LivingEntity.swing`, so on the server through `handleAnimate`),
  `Item.canDestroyBlock`/`IItemExtension.canAttackBlock` (whichever 21.11.48 has), `ThrownEnderpearl.getOwner`,
  `Entity.saveWithoutId` and whether it writes `Passengers`, `ServerLevel.getEntity(UUID)`,
  `Scoreboard.getObjective/getPlayerScoreInfo`, `References.ENTITY`, `PlayerInteractEvent.EntityInteract`,
  `Level.clip(ClipContext)`, `ServerPlayer.teleportTo`.
- 1.12.2 ids kept: items `npcmobcloner`, `npcscripter`, `npcmounter`, `npcteleporter`, `npcsoulstoneempty`,
  `npcsoulstonefilled`, `npcmovingpath`; blocks `npcwaypoint`, `npcborder`, `npcredstoneblock`, `npcmailbox`,
  `npccarpentybench` (1.12.2 spelling). Components `customnpcs:soulstone`, `customnpcs:cloner_settings`,
  `customnpcs:pather_target`. Block entity types `customnpcs:waypoint`, `customnpcs:border`, `customnpcs:redstone`.
- Block entity keys are the 1.12.2 keys (spec goals 6-8). No new NBT keys on the NPC.
- Constants (spec goal 14): `SOULSTONE_ANIMALS = true`, `SOULSTONE_NPCS = false`, `NPC_NAV_RANGE = 32`. Tools
  (cloner, pather, teleporter) need `Permissions.COMMANDS_GAMEMASTER` as `ItemNpcWand` does; soulstones need none.
- Messages are translatable with the 1.12.2 `en_us.lang` text, added to `en_us.json` and `LangTest`; the cloner
  failure stays the 1.12.2 literal `Failed to create an entity out of your clone`.
- **A custom Brigadier `ArgumentType` must be registered like `NpcNameArgument`, or ops cannot join**
  (`command_tree_can_be_synced_to_clients` guards this). This plan adds no command.
- **`EntityArgument.players()` rejects UUID selectors:** tests that run commands address mock players as
  `@a[tag=<unique tag>]`.
- **Mock GameTest players are creative.** Use `NpcCommandGameTests.survivalServerPlayer(h[, name[, uuid, messages]])`
  wherever survival matters (border, soulstone use-up, cloner/pather permission tests use a gamemaster survival player
  where needed). **Mock players are not ticked**: block entities are, so the waypoint, border and redstone tests just
  wait (`h.runAfterDelay`/`succeedWhen`); post `PlayerTickEvent.Post` yourself only for player-tick logic.
  `placeNewPlayer` fires `PlayerLoggedInEvent`; use `returningSurvivalPlayer` for a re-login that reloads the saved file.
- **Server-wide state needs its own GameTest environment** (`TestEnvironmentDefinition`), never flipped inside a test:
  the frozen-NPC redstone test runs in the existing `FreezeResetEnvironment` environment.
- **GameTests share one level, one world folder and the server registries, and run in parallel.** Each test places
  its blocks inside its own structure, uses unique waypoint names, quest ids, clone names and player tags (prefix the
  test's short name, e.g. `GtWayA`), and cleans up in `finally`. Lists and replies are asserted with `contains`, never
  counts.
- **`player.getData(...)` creates the attachment**, so "absent" never means "not done": quest progress is read through
  `PlayerQuests.progress`.
- **Anything that pays out or chains steps gets a reentrancy check**: a soulstone stores an entity once and is used
  only after a successful spawn; a waypoint marks found once; the cloner never loses its settings. Every cost or
  condition is checked in full before anything is taken.
- **The teleporter checks the result of its teleport**; nothing else in this slice charges for a move.
- **Never block the server thread on the network** (no `nameToIdCache().get`); names come from entities.
- No time-based data is imported in this slice; one unreadable legacy item tag must never drop its stack (it stays in
  `custom_data`, logged once).
- **TDD:** a failing test first, watched failing for the right reason (**the RED output goes in the task report**; in
  2d-4 two implementers wrote tests and code together and had to redo the task). **A test that passes before the
  change is a guard: mutation-check it and record the mutation and result in the ledger.** Fixture data uses real
  1.12.2 ids (`minecraft:red_flower`, `minecraft:log`, `Pig`/`minecraft:pig`, `customnpcs:npcsoulstonefilled` with
  1.12.2 `Damage`/`tag`) so the upgrade is exercised.
- The suite before this slice is **235 JUnit + 454 GameTests** and must stay green. Known flakes (re-run once and
  note): `spawn_cycle_day_respawns_by_day`, `exit_kill_loot_xp_respawn`, `standing_body_random_look_turns_head`,
  `pausing_wanderer_starts_at_1122_pace`, `exit_ranged_npc_shoots_then_switches_to_melee`,
  `wanderer_outside_range_walks_home`, `flying_wanderer_under_low_ceiling_is_unharmed`, `day_shelter_seeker_finds_shade`,
  `data_merge_moving_state_wanders`, `no_burn_under_roof`.
- New GameTests go in `src/main/java/noppes/npcs/gametest/NpcBlockGameTests.java` (blocks, availability) and
  `NpcItemGameTests.java` (items, legacy items), registered in `NpcGameTests`, reusing `NpcStoryGameTests` helpers
  (`questPlayer`, `newQuest`, `objective`, `removePlayer`), `NpcEconomyGameTests` helpers, `NpcCommandGameTests`
  player helpers and the `NpcCombatGameTests.ARENA` structure (widen to package-private where needed). Fixtures in
  `src/main/resources/data/customnpcs/gametest_fixture/items/` as `CloneText` text with NBT type suffixes.
- **Shell:** `set -o pipefail` in every piped command; long output to files, read the tail. The gate `$L/check.sh`
  takes several minutes: run it with a 10-minute timeout.
- **Commits:** commit locally on `master` after each task; never push. Never run `runClient`; client-visible checks go
  to "Manual runClient checks still owed" in `docs/PORTING_PLAN.md` (Task 11).

## Proposed rulings (for the user's approval)

1. **Scope.** In: waypoint, border and redstone blocks with their behaviour; soulstones; the pather's NPC and block
   clicks; the cloner's sneaking summon; the teleporter's swing; `Availability` (the border and redstone block need
   it); the three components and the legacy item upgrade. Registered without behaviour: mailbox (3 types), carpentry
   bench, mounter, scripter. Out: every screen and packet, the mounter's mounting, recipes, roles, the other 1.12.2
   items and blocks. Cost if wrong: the slice grows by a task per item moved in; `Availability` is the largest task
   (Task 2) and the one to cut first, which would leave the border and the redstone block out too.
2. **1.12.2 ids kept** for all twelve, including `npccarpentybench`. Cost if wrong: a later rename needs an id
   remap for every saved world.
3. **Mailbox and carpentry bench registered as plain placeable blocks** (rotation; the mailbox's `type` 0..2 from the
   1.12.2 damage) so imported 1.12.2 stacks of them are not dropped. Cost if wrong: two placeholder blocks with no
   screen until stage 4; leaving them out drops those stacks at import, for good.
4. **One data component per item** (`soulstone`, `cloner_settings`, `pather_target`), synced to clients; the pather
   stores the NPC's UUID and level key instead of the session entity id. Cost if wrong: a component rename later needs
   a DataFixer of our own.
5. **1.12.2 item tags converted in `LegacyItems.fix`** (every import path), the stored entity data upgraded only when
   released or summoned (`DataVersion` 1343 marks it). A tag that does not convert stays in `custom_data`, logged.
   Cost if wrong: a stone upgraded at release logs its dropped keys then, not at import.
6. **`Availability` ported now** as a lossless evaluator with the 1.12.2 keys and old forms; regions treat the player
   as outside every region (no regions exist yet), stored data sees an empty store (stage 5); three 1.12.2 load bugs
   fixed; not wired into dialogs or quest drops yet. Cost if wrong: a border relying on a region condition turns back
   `InSide` players until regions are ported.
7. **Waypoint:** every 10 ticks, players in the range box, name equals (case-sensitive), the 2d-3 step rules, chat
   line only with `ShowProgressInChat` (1.12.2), then the completion check. Cost if wrong: a quest that expected the
   line always (as `/noppes quest objective` sends it) shows none here.
8. **Border:** the 1.12.2 push (block in front, climbing to air within the height, action-bar message), creative
   passes unless `Bordercreative`, pearls discarded when their thrower is pushed, adjacent settings copied on
   placement; the block state's `rotation` is the source of truth. Cost if wrong: none for 1.12.2 data (worlds do not
   carry over).
9. **Redstone block:** the 1.12.2 on/off ranges and tick rate, 15 strong and weak power, off while NPCs are frozen,
   availability keys at the root of the block entity compound. Cost if wrong: none for 1.12.2 data.
10. **Soulstones:** anyone may use them; animals yes, NPCs no (1.12.2 defaults, constants); stored without passengers;
    a new UUID per release; the stone used only after a successful spawn. Cost if wrong: a server that wants NPC
    stones waits for the config slice.
11. **Tools are gamemaster-only** (cloner, pather, teleporter, as the wand); the cloner keeps its settings on a
    failed summon; the teleporter never breaks blocks; the wand, cloner, mounter and scripter claim NPC clicks
    without stop-and-look. Cost if wrong: non-op builders cannot use the tools until a permissions slice.
12. **No new commands:** `/data merge block` and `/give` components until the stage 4 editors. Cost if wrong: admins
    type NBT by hand for now (the manual check list shows the commands).
13. **2d-4 deferred minors:** only the stale `payMoney` javadoc is taken; the outbox crash-window duplicate, outbox
    expiry and the rest wait for a mail follow-up, since nothing here touches mail. Cost if wrong: they stay open one
    more slice.
14. **Progress card:** server core 55 % → 60 %, overall ~19 % → ~21 % (2 × 100 % + 30 × 60 % + 44 × 2 %, over 100).
    Cost if wrong: a cosmetic estimate.

## Review Focus

1. **A soulstone used twice in one tick, or on a mob carrying a rider** (a jockey): one stone, one entity removed,
   the rider stays in the world and is not inside the stone. Task 6 `store_twice_gives_one_stone`,
   `store_leaves_rider_out`.
2. **A waypoint whose name matches an objective that is not reached yet** (`Step` 1 quest, an earlier objective
   open) or a quest already complete: nothing marked, no chat line. Task 3 `waypoint_respects_step_order`.
3. **A border pushing a player in a cramped spot** (the block in front is solid up to the height): the player still
   ends at the column's top checked block, never behind the border; a creative player is never moved. Task 5
   `border_climbs_to_air`, `border_spares_creative`.
4. **A 1.12.2 stack whose tag does not convert** (a filled soulstone whose `Entity` is a string, a pather with no
   UUID): the stack survives, the tag stays in `custom_data`, one log line. Task 9
   `unconvertible_tag_keeps_stack`.
5. **A pather registered to an NPC that has since died, unloaded or changed level**: a block click does nothing and
   says nothing (1.12.2), never throws. Task 7 `pather_with_missing_npc_does_nothing`.

---

### Task 1: Registration: blocks, items, components, assets

**Files:**
- Create: `registry/NpcBlocks.java`, `registry/NpcComponents.java`, `blocks/{BlockWaypoint,BlockBorder,BlockNpcRedstone,
  BlockMailbox,BlockCarpentryBench}.java` (shapes, properties, no behaviour yet beyond rotation/type on placement and
  the redstone signal from `active`), `items/{ItemNpcCloner,ItemNpcScripter,ItemMounter,ItemTeleporter,
  ItemSoulstoneEmpty,ItemSoulstoneFilled,ItemNpcMovingPath}.java` (tooltips only), the three component records
  (`items/SoulstoneData`, `items/ClonerSettings`, `items/PatherTarget`) with codecs and stream codecs
- Modify: `registry/NpcItems.java` (items, creative tab order: wand, cloner, mounter, scripter, teleporter, pather,
  empty soulstone, waypoint, border, redstone, mailbox ×3 types, bench), `registry/NpcRegistries.java` if needed,
  `CustomNpcs.java` (`NpcBlocks.init()`, `NpcComponents.init()`), `en_us.json` + `LangTest`
- Assets: `assets/customnpcs/{items,models/item,models/block,blockstates}/…`, `textures/block/{border,border_side,
  waypoint,npcredstoneblock,npcredstoneactiveblock}.png`, `textures/item/npcsoulstone{empty,filled}.png`;
  `data/customnpcs/loot_table/blocks/{npcwaypoint,npcredstoneblock,npcmailbox,npccarpentybench}.json` (mailbox keeps
  `type` through `copy_state`)
- Test: `gametest/NpcItemGameTests.java` (new, registered), `src/test/java/noppes/npcs/items/ComponentsTest.java`

**Interfaces:**
- Produces:
  - `NpcBlocks.WAYPOINT|BORDER|REDSTONE|MAILBOX|CARPENTRY_BENCH` (`DeferredBlock`), their `…_ITEM`, and
    `NpcBlocks.WAYPOINT_BE|BORDER_BE|REDSTONE_BE` (`Supplier<BlockEntityType<…>>`, filled in Tasks 3-5; register the
    types here with the block entity classes as empty shells).
  - `BlockBorder.ROTATION`, `BlockCarpentryBench.ROTATION`, `BlockMailbox.ROTATION` (`IntegerProperty` 0..3),
    `BlockMailbox.TYPE` (0..2), `BlockNpcRedstone.ACTIVE` (`BooleanProperty`).
  - `NpcItems.MOB_CLONER|SCRIPTER|MOUNTER|TELEPORTER|SOULSTONE_EMPTY|SOULSTONE_FILLED|MOVING_PATH`.
  - `record SoulstoneData(CompoundTag entity, int dataVersion, String name, Optional<String> displayName,
    Optional<String> extraText)`; `record ClonerSettings(String name, int tab, boolean serverClone,
    Optional<CompoundTag> entityNbt, int dataVersion)`; `record PatherTarget(UUID npc, ResourceKey<Level> level)`;
    `NpcComponents.SOULSTONE|CLONER_SETTINGS|PATHER_TARGET`.
  - `static final` constants in `items/NpcItemRules`: `SOULSTONE_ANIMALS`, `SOULSTONE_NPCS`, `NPC_NAV_RANGE`, and
    `static boolean isGamemaster(Player)`.

- [ ] **Step 1: Write the failing tests.** JUnit `ComponentsTest`: each record round-trips through its codec with
  `NbtOps` (`SoulstoneData` with and without the optionals; `ClonerSettings` server and embedded forms;
  `PatherTarget` with `Level.NETHER`). GameTests: `items_and_blocks_registered` (every id above resolves in
  `BuiltInRegistries`; the filled soulstone is not in the creative tab, the others are);
  `waypoint_breaks_into_itself` (place, `level.destroyBlock(pos, true)`, an item entity of `npcwaypoint` nearby);
  `border_is_unbreakable` (`getDestroySpeed` < 0); `mailbox_keeps_type_when_broken` (type 2 placed and broken → the
  dropped stack places type 2: the stack's `minecraft:block_state` holds `type: "2"`);
  `redstone_block_signal_follows_active` (`getSignal`/`getDirectSignal` 15 when `active`, 0 otherwise; a lamp beside it
  lights when the state is set active). `LangTest` covers the new keys.
- [ ] **Step 2:** `./gradlew test --tests noppes.npcs.items.ComponentsTest` → FAIL (classes missing); the GameTests
  fail to compile → record the RED output.
- [ ] **Step 3: Implement** registration, properties (spec goal 1), placement rotation (`rotation` from the placer's
  horizontal facing, 1.12.2 index), models and loot tables, lang names (`tile.npcwaypoint.name` → `block.customnpcs.
  npcwaypoint` etc., with the 1.12.2 text) and the `info.item.*` tooltip keys.
- [ ] **Step 4:** PASS; `$L/check.sh` green (235 + new JUnit, 454 + new GameTests).
- [ ] **Step 5: Commit** "Register the 1.12.2 tool items, soulstones and simple blocks with their components".

### Task 2: Availability

**Files:**
- Create: `availability/Availability.java`
- Modify: `gametest/NpcBlockGameTests.java` (new, registered)
- Test: `src/test/java/noppes/npcs/availability/AvailabilityTest.java`

**Interfaces:**
- Consumes: `PlayerDialogData` (read dialogs), `PlayerQuests.canAccept/isComplete`, `PlayerQuestData`,
  `FactionRegistry`/`FactionChecks` (stance from points), `PlayerMoney.of`, `PlayerQuests.compareItems`,
  `LegacyItems` is **not** used here (items in an availability compound are already current; legacy ones were
  upgraded by 2d-3's `StoryUpgrader`).
- Produces: `final class Availability`: `static Availability load(CompoundTag holder)` (reads the keys from `holder`;
  keeps a copy), `CompoundTag save()` (the held compound, unknown keys kept, the old key forms rewritten to the
  current ones only if something changed them *(builder: simplest is to return the copy unchanged)*), `boolean
  hasOptions()`, `boolean isAvailable(ServerPlayer p)`. Enums are the 2a `constants/EnumAvailability*`.

- [ ] **Step 1: Write the failing tests.** JUnit `AvailabilityTest` (parse only): `empty_has_no_options`;
  `reads_current_lists` (dialogs, quests, factions, scoreboards, player names with per-entry `Availability`, money,
  health, `OnlyGM`, min level, day time `[18, 6]`); `reads_old_forms` (`AvailabilityDayTime:1` (Day) → `[6, 18]`,
  `AvailabilityDialogId:5, AvailabilityDialog:1` → dialog 5 `After`, `AvailabilityQuestId:7, AvailabilityQuest:2` →
  **quest** 7, not a dialog (fixed bug)); `player_name_type_per_entry` (`[{Name:"Bo", Availability:1}]` with no root
  key → `Except`, fixed bug); `lists_capped_at_10`; `unknown_keys_survive_save`.
  GameTests (survival player, conditions written as compounds): `availability_daytime` (`setDayTime` 1000 → hour 7:
  `[6,18]` passes, `[18,6]` fails); `availability_dialog_and_quest` (read dialog / finished quest via
  `PlayerDialogData`/`PlayerQuests.finish`); `availability_faction_stance` (points under neutral → `Is Hostile`
  passes); `availability_scoreboard` (objective `gtavail`, score 5: `BIGGER 4` passes, `EQUAL 6` fails, no score fails);
  `availability_money_and_items` (coins 10: `SMALLER 20` passes; item slot 0 a diamond `Contains`: fails, then passes
  with a diamond); `availability_names_health_gm_level` (`Only` other name fails; health 50 % with `>` 60 fails;
  `OnlyGM` fails in survival; min level 3 fails at level 2); `availability_unported_families` (region `InSide` fails,
  `OutSide` passes; stored data `ONLY` fails, `EXCEPT` passes).
- [ ] **Step 2:** FAIL (class missing) → RED output in the report.
- [ ] **Step 3: Implement** spec goal 5, 1.12.2 order, hour = `((dayTime + 30000) % 24000) / 1000`, a wrapped window
  when start > end, scoreboard read without creating a score.
- [ ] **Step 4:** PASS; `$L/check.sh` green.
- [ ] **Step 5:** mutation: read the player-name type from the root key → `player_name_type_per_entry` fails; revert;
  ledger.
- [ ] **Step 6: Commit** "Port Availability with the 1.12.2 keys and old forms".

### Task 3: Waypoint block and LOCATION objectives

**Files:**
- Create: `blocks/entity/WaypointBlockEntity.java`
- Modify: `blocks/BlockWaypoint.java` (entity block + server ticker), `quest/QuestEvents.java` (`findLocation`),
  `quest/PlayerQuests.java` (remove the stale "Money, donat and mail rewards come with 2d-4" javadoc above `payMoney`,
  2d-4 deferred minor T1), `NpcBlockGameTests`

**Interfaces:**
- Consumes: `QuestEvents.countProgress` (2d-3, private: reuse it), `PlayerQuestData.ActiveQuest.found/setFound`,
  `Quest.showProgressInChat()` (add the getter if 2d-3 kept only the raw key).
- Produces: `WaypointBlockEntity`: `String name()`, `int range()` (≥ 2), keys `LocationName` (written only when not
  empty), `LocationRange`; `static void serverTick(Level, BlockPos, BlockState, WaypointBlockEntity)`.
  `static boolean QuestEvents.findLocation(ServerPlayer p, String name)` (true if any objective was marked).

- [ ] **Step 1: Write the failing GameTests** (survival quest players; quests saved into the server registry with
  unique ids and removed in `finally`; waypoint data set with `/data merge block` through
  `h.getLevel().getServer().getCommands()` or directly via `loadWithComponents`):
  - `waypoint_completes_location_objective`: `Instant` quest, LOCATION `GtWayA`, `ShowProgressInChat` 1; waypoint
    `GtWayA` range 3, player 2 blocks away → within 20 ticks the quest is finished (turned in) and the player got
    `quest.message.location.1`.
  - `waypoint_out_of_range_or_other_name`: player 6 blocks away → not found; waypoint `GtWayB` → not found.
  - `waypoint_respects_step_order` (Review Focus 2): `Step` 1 quest with a MANUAL objective then LOCATION `GtWayC` →
    not found while the manual one is open; after `setProgress` of the manual one → found.
  - `waypoint_marks_once`: player stays 40 ticks → one chat line; `ShowProgressInChat` 0 → found, no line.
  - `waypoint_range_floor_and_unnamed`: `LocationRange:0` reads as 2; no `LocationName` → nothing happens.
  - `waypoint_data_round_trips`: save/load keeps both keys and an unknown `CustomNPCsData` key.
- [ ] **Step 2:** FAIL → RED output.
- [ ] **Step 3: Implement** spec goal 6 (box = block AABB inflated by `range`; tick every 10).
- [ ] **Step 4:** `$L/check.sh` green, including the 2d-3 location command tests.
- [ ] **Step 5:** mutation: drop the step-1 rule (offer every objective) → `waypoint_respects_step_order` fails; revert;
  ledger.
- [ ] **Step 6: Commit** "Complete LOCATION quest objectives at waypoint blocks".

### Task 4: Redstone block

**Files:**
- Create: `blocks/entity/RedstoneBlockEntity.java`
- Modify: `blocks/BlockNpcRedstone.java` (entity block, ticker, neighbour updates on place/remove), `NpcBlockGameTests`

**Interfaces:**
- Consumes: `Availability` (Task 2) loaded from the block entity's own compound root; `CustomNpcs.freezeNpcs`.
- Produces: `RedstoneBlockEntity` with the spec goal 8 keys and defaults; `static void serverTick(...)`.

- [ ] **Step 1: Write the failing GameTests:**
  - `redstone_turns_on_near_and_off_away`: default ranges, survival player 5 blocks away → `active` and a lamp beside
    it lit within 30 ticks; player moved 25 away → off and lamp unlit within 30 ticks.
  - `redstone_hysteresis`: active, player moved to 15 blocks (outside on 12, inside off 20) → stays on.
  - `redstone_detailed_ranges`: `BlockIsDetailed`, `BlockOnRangeY:1`: player 3 above → off; level with it → on.
  - `redstone_availability_gates`: root `OnlyGM:1b` → survival player near → stays off.
  - In the `FreezeResetEnvironment` environment: `redstone_off_when_npcs_frozen`: active block, `freezenpcs true` →
    off on the next check.
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 8. **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: use the on-range for turning off → `redstone_hysteresis` fails; revert; ledger.
- [ ] **Step 6: Commit** "Power the redstone block for qualifying players".

### Task 5: Border block

**Files:**
- Create: `blocks/entity/BorderBlockEntity.java`
- Modify: `blocks/BlockBorder.java` (entity block, ticker, `setPlacedBy` adjacent copy), `en_us.json` + `LangTest`
  (`availability.areaNotAvailable`, `copy.settings.adjacent.block`), `NpcBlockGameTests`

**Interfaces:**
- Consumes: `Availability` (Task 2) from `BorderAvailability`.
- Produces: `BorderBlockEntity`: `copySettingsFrom(BorderBlockEntity)` (availability, height, message, creative; not
  rotation), keys of spec goal 7; `static void serverTick(...)`; `static BlockPos pushTarget(Level, BlockPos border,
  int rotation, int startY, int height)`.

- [ ] **Step 1: Write the failing GameTests** (survival player placed inside the border column):
  - `border_turns_back_failing_player`: `BorderAvailability:{OnlyGM:1b}`, rotation 0 → within 5 ticks the player
    stands at the centre of the block north of the border, at their start height; the action-bar message
    `availability.areaNotAvailable` was sent (capture with the `messages` helper or `ServerPlayer` mock).
  - `border_lets_qualifying_player_pass`: empty availability → not moved.
  - `border_spares_creative` (Review Focus 3): creative mock player → not moved; with `Bordercreative:1b` → moved.
  - `border_climbs_to_air` (Review Focus 3): the block in front solid for 2 blocks → the player lands 2 higher; solid up
    to `BorderHeight:2` → lands at the last checked block, still in front.
  - `border_discards_pushed_players_pearl`: an ender pearl owned by a failing survival player placed in the column →
    removed and the player moved; a pearl of a qualifying player → kept.
  - `border_copies_adjacent_settings`: border A with height 4 and a message; border B placed beside through
    `setPlacedBy` with a player placer → B has height 4 and the message, its own rotation, and the player got
    `copy.settings.adjacent.block`.
  - `border_rotation_from_data`: `/data merge block … {BorderRotation:2}` → the block state's `rotation` is 2 after a
    tick and the push goes south.
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 7 (`teleportTo` the centre; action-bar via
  `displayClientMessage(…, true)`). **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: skip the creative check → `border_spares_creative` fails; revert; ledger.
- [ ] **Step 6: Commit** "Turn back players at border blocks".

### Task 6: Soulstones

**Files:**
- Modify: `items/ItemSoulstoneEmpty.java`, `items/ItemSoulstoneFilled.java`, `CustomNpcs.java` (register the
  `PlayerInteractEvent.EntityInteract` handler), `en_us.json` + `LangTest` (`availability.permission` if missing,
  `error.failedToSpawn`), `NpcItemGameTests`

**Interfaces:**
- Consumes: `SoulstoneData`, `NpcComponents.SOULSTONE` (Task 1), `CloneStore.cleanTags`, `LegacyCloneUpgrader.upgrade`,
  `NpcItemRules` constants.
- Produces: `static boolean ItemSoulstoneEmpty.store(LivingEntity target, ItemStack stack, ServerPlayer player)`;
  `static @Nullable Entity ItemSoulstoneFilled.release(@Nullable ServerPlayer player, ItemStack stack, ServerLevel
  level, BlockPos pos)` (upgrades legacy data first; a new UUID; NPCs homed on the spot).

- [ ] **Step 1: Write the failing GameTests** (survival player unless stated):
  - `store_animal_gives_filled_stone`: a pig, 2 empty stones in hand → pig removed, 1 empty stone left, a filled stone
    whose component `name` is the pig's description id, `entity` has no `UUID` problem on release.
  - `store_refuses_player_and_npc`: another mock player and a default NPC → nothing stored, `availability.permission`
    sent, stones unchanged.
  - `store_twice_gives_one_stone` (Review Focus 1): `store` called twice on the same pig → one filled stone, one empty
    used.
  - `store_leaves_rider_out` (Review Focus 1): a pig ridden by a chicken → the stone's entity has no `Passengers`, the
    chicken is still in the level.
  - `release_spawns_with_new_uuid`: release at a block → a pig standing at `y + 1.2` above it, full health, UUID ≠ the
    stored one; creative player releases twice → two pigs, two UUIDs, stone kept.
  - `release_failure_keeps_stone`: a stone whose entity id is `minecraft:not_an_entity` → `null`,
    `error.failedToSpawn` sent, stone kept.
  - `creative_store_keeps_empty_stone`.
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 9 (store through the main-hand
  `EntityInteract` event, cancelled when handled; `useOn` releases). **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: drop the removed/dead check → `store_twice_gives_one_stone` fails; revert; ledger.
- [ ] **Step 6: Commit** "Catch and release entities with soulstones".

### Task 7: Pather and tool clicks on NPCs

**Files:**
- Modify: `items/ItemNpcMovingPath.java`, `entity/EntityCustomNpc.java` (`interact`: wand, cloner, mounter, scripter
  claim the click and clear the target; the pather registers), `en_us.json` + `LangTest` (`message.pather.register`,
  `message.pather.home`, `message.pather.added`, `message.pather.warn.added`), `NpcItemGameTests`

**Interfaces:**
- Consumes: `PatherTarget`, `NpcComponents.PATHER_TARGET` (Task 1), `DataAI.getMovingType/getMovingPath/
  setMovingPath/setStartPos`, `NpcItemRules.NPC_NAV_RANGE`.
- Produces: `static void ItemNpcMovingPath.register(EntityCustomNpc npc, ItemStack stack, ServerPlayer player)`;
  `static @Nullable EntityCustomNpc ItemNpcMovingPath.target(ItemStack stack, MinecraftServer server)`.

- [ ] **Step 1: Write the failing GameTests** (gamemaster mock player):
  - `pather_registers_npc_once`: interact with an NPC → component holds its UUID and level, one
    `message.pather.register`; again → no second message.
  - `pather_sets_home_for_non_path_npc`: `MovingType` 0, use on a block → start position = that block,
    `message.pather.home`.
  - `pather_appends_points`: `MovingType` 2 with an empty path → first click adds the point with no warning (fixed
    1.12.2 crash); same block again → not added; a block 40 away → added with `message.pather.warn.added`.
  - `pather_finds_npc_in_other_level`: NPC in the nether (as 2d-4's cross-dimension test) → registered and its home
    set from an overworld click. If the mock setup cannot place it there, record it and move the check to the manual
    list (Task 11).
  - `pather_with_missing_npc_does_nothing` (Review Focus 5): registered NPC discarded → block click changes nothing,
    sends nothing, no exception.
  - `pather_needs_gamemaster`: survival non-op → `availability.permission`, nothing changed.
  - `tools_claim_npc_click`: an NPC targeting a zombie; right-click with the cloner → target cleared, the NPC is not
    interacting with the player (`interactingEntities` empty); same for the wand.
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goals 10 and 13. **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: compare the new point with the first point instead of the last → `pather_appends_points`
  fails; revert; ledger.
- [ ] **Step 6: Commit** "Set NPC homes and patrol points with the pather".

### Task 8: Mob cloner summon and teleporter

**Files:**
- Modify: `items/ItemNpcCloner.java`, `items/ItemTeleporter.java`, `command/CmdClone.java` (expose the ground helper
  if private), `NpcItemGameTests`

**Interfaces:**
- Consumes: `ClonerSettings`, `NpcComponents.CLONER_SETTINGS` (Task 1), `CloneStore.of/read/resolve`,
  `CmdClone.spawnClone`, `LegacyCloneUpgrader`.
- Produces: `static @Nullable Entity ItemNpcCloner.summon(ServerPlayer p, ItemStack stack, BlockPos clicked)`;
  `static boolean ItemTeleporter.jump(ServerPlayer p)` (true when teleported).

- [ ] **Step 1: Write the failing GameTests** (gamemaster player):
  - `cloner_summons_server_clone`: clone `GtClonerA` written to tab 1 through `CloneStore`; cloner with
    `{Name:"GtClonerA", Tab:1, isServerClone:true}`, sneaking `useOn` a block → an NPC named like the clone stands on
    the block (`clicked.above()`), start position there.
  - `cloner_summons_embedded_nbt`: `EntityNBT` of an NPC (current form) → spawned; the settings gain `Name` when empty.
  - `cloner_missing_clone_keeps_settings`: `Name` not in the store → the 1.12.2 literal message, component unchanged.
  - `cloner_without_sneak_does_nothing`.
  - `teleporter_jumps_to_looked_block`: player at the arena floor looking at a pillar top 10 blocks away → `jump` true,
    the player at its centre, `y + 1`; nothing in sight within 80 → false, not moved.
  - `teleporter_never_breaks_blocks`: the item refuses block breaking (`canDestroyBlock`/`canAttackBlock` false).
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goals 11 and 12 (`jump` called from `onEntitySwing`
  for the main hand). **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: clear the settings on failure (1.12.2) → `cloner_missing_clone_keeps_settings` fails;
  revert; ledger.
- [ ] **Step 6: Commit** "Summon stored clones with the cloner and jump with the teleporter".

### Task 9: 1.12.2 item tags to components

**Files:**
- Modify: `util/LegacyItems.java` (post-fix hook), `items/ItemSoulstoneFilled.java` / `ItemNpcCloner.java` (upgrade
  legacy entity data at release/summon: NPC → `LegacyCloneUpgrader`, other → DataFixer `References.ENTITY` from 1343),
  `NpcItemGameTests`
- Fixtures: `items/legacy_stones.json` (a 1.12.2 inventory list: a filled soulstone `{id:"customnpcs:npcsoulstonefilled",
  Count:1b, Damage:0s, tag:{Entity:{id:"minecraft:pig", Health:10.0f, …}, Name:"entity.Pig.name"}}`, a filled stone
  holding a 1.12.2 NPC (2d-2 clone fixture form), a cloner with `Settings`, a pather with `NPCUUIDMost/Least`,
  `NPCDIM:-1`, `NPCID:5`, a mailbox `Damage:2s`, a bench, a stone with `Entity:"broken"`)

**Interfaces:**
- Consumes: Task 1 components, Tasks 6 and 8 release/summon.
- Produces: `LegacyItems.fix` returns the stack with components; `static void LegacyItems.upgradeTags(CompoundTag
  fixed, String where, List<String> notes)` (moves the 1.12.2 keys out of `components."minecraft:custom_data"` into
  the component; leaves them and notes once when they do not convert).

- [ ] **Step 1: Write the failing GameTests:**
  - `legacy_soulstone_becomes_component`: fixed stack has `customnpcs:soulstone` with `dataVersion` 1343 and no
    `custom_data`; releasing it spawns a pig with health 10.
  - `legacy_npc_soulstone_releases_upgraded_npc`: the NPC stone releases an NPC with its 1.12.2 name and an upgraded
    held item.
  - `legacy_cloner_and_pather_convert`: `cloner_settings` name/tab/serverClone; `pather_target` UUID from Most/Least
    and level nether.
  - `legacy_mailbox_type_and_bench_kept`: mailbox stack places type 2; bench stack loads.
  - `unconvertible_tag_keeps_stack` (Review Focus 4): `Entity:"broken"` → the stack loads, still a filled soulstone,
    the tag left in `custom_data`, one note.
  - `legacy_items_survive_mail_import`: the 2d-4 player mail import with a mail holding the 1.12.2 soulstone → the
    mailbox's item has the component (exercises the existing import path).
- [ ] **Step 2:** FAIL (today the stacks load with `custom_data` only, or are dropped) → RED output.
- [ ] **Step 3: Implement** spec goal 4; record in the report where the DataFixer left `Damage` and the tag.
- [ ] **Step 4:** `$L/check.sh` green, including the 2d-2/2d-3/2d-4 import tests.
- [ ] **Step 5:** mutation: skip the entity upgrade at release → `legacy_npc_soulstone_releases_upgraded_npc` fails;
  revert; ledger.
- [ ] **Step 6: Commit** "Turn 1.12.2 item tags into components".

### Task 10: Exit test

**Files:**
- Modify: `NpcBlockGameTests`

- [ ] **Step 1: Write the exit GameTest** `exit_waypoint_border_story` (spec goal 15): a quest loaded from a 1.12.2
  fixture (2d-3 `quests/` form, LOCATION `GtExitTown`, `Instant`) started for a survival tagged player; a border whose
  `BorderAvailability` needs that quest `After` turns the player back; a waypoint `GtExitTown` beside the start finishes
  the quest when the player stands in range; the border then lets them stay in its column; a redstone block with the
  same availability (root keys) lights a lamp; the Task 9 legacy pig stone releases a pig on a block. `finally`:
  remove the quest and player.
- [ ] **Step 2:** run; if it passes at once (a guard over Tasks 2-9), mutation: the border ignores availability → it
  fails; ledger.
- [ ] **Step 3:** `$L/check.sh` green. **Step 4: Commit** "Add the 2d-5 exit test".

### Task 11: Porting plan, README and progress card

**Files:**
- Modify: `docs/PORTING_PLAN.md`, `README.md`, `docs/progress.svg`

- [ ] **Step 1: `docs/PORTING_PLAN.md`:** a **2d-5 ✅** paragraph (ported parts, the approved rulings, controller
  rulings, fixed 1.12.2 bugs, where the DataFixer left the legacy tags, review fixes, deferred minors including the
  2d-4 ones still open, mutation checks, test counts, flakes seen); tick items 5 and 6 of stage 2 as far as they go
  (mailbox/bench screens, mounter, scripter, recipes and the editors noted as stage 3/4); "Next slices" updated; add to
  "Manual runClient checks still owed": the waypoint, border, redstone (on and off textures), mailbox (three types,
  rotation) and bench render and drop correctly; soulstone and tool icons and tooltips show (filled stone shows the
  entity name, cloner its clone name); `/data merge block <pos> {LocationName:"Town",LocationRange:5}` and
  `{BorderAvailability:{OnlyGM:1b}}` work from chat; the border's action-bar message shows translated; the teleporter
  jump feels right and never breaks blocks in survival; the pather's chat lines show translated; the cross-level pather
  check if Task 7 moved it here.
- [ ] **Step 2: `README.md`:** the progress table (server core 60 %), the "features" and "not yet" lists (blocks and
  tools without screens; screens still missing); **`docs/progress.svg`**: title and alt text `~21%`, main bar width
  `760 × 0.21 = 160`, server core bar `460 × 0.60 = 276` and `60%` (recompute both from the table's weights if the
  final rulings change the estimate).
- [ ] **Step 3:** `$L/check.sh` green. **Step 4: Commit** "Finish stage 2d-5: porting plan, README and progress".

### End of slice

- 3 full gate runs (`$L/check.sh`), green each time (known flakes re-run once and noted). **If a fix wave lands after
  those runs, run the 3 gate runs again.**
- One fresh Opus reviewer reads the slice diff with the spec, this plan's Review Focus and the ledger rulings; one fix
  wave for Critical/Important findings, each RED → GREEN.
- Final report: rulings made (with cost if wrong), deferred minors, JUnit and GameTest counts, nothing pushed.

**Executor setup:** ledger at `.superpowers/sdd/2026-12-13-stage-2d5-items-blocks/progress.md`; copy `check.sh` from
`.superpowers/sdd/2026-12-12-stage-2d4-transport-bank-mail/` and change its `L=` line to
`L=.superpowers/sdd/2026-12-13-stage-2d5-items-blocks`; `$L` above is that directory. Copy and update
`global-constraints.md`, `implementer-rules.md` and `reviewer-rules.md` from the 2d-4 ledger (add the lessons in Global
Constraints above, in particular: the RED output goes in every task report). Execution is subagent-driven with no
check-ins between tasks, 3 full gate runs at the end (again after a late fix wave), one final Opus review, one fix
wave, then the final report.
