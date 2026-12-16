# Stage 2d-6: NPC Jobs Without Screens Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** the server behaviour of the 1.12.2 guard, healer, farmer, follower, chunk loader, conversation, item giver and
spawner jobs, set by `/data merge entity` on the 1.12.2 keys; the bard, puppet and builder keys kept; NPC chat lines;
the follow goal the roles will reuse; the item giver's player record with its 1.12.2 import; the 2d-4 outbox
crash-window duplicate and outbox expiry fixed.

**Architecture:** `noppes.npcs.roles.JobType` + `JobInterface` and one class per job (1.12.2 names), held by the NPC
(`EntityCustomNpc.job`, selected by the root key `NpcJob`, the job's keys on the NPC root as 1.12.2); `ai.NpcJobGoal`
runs the job hooks; `ai.movement.NpcFollowGoal` follows `getOwner()`; `util.NpcLines.say` sends chat lines;
`world.GlobalData` (`SavedData` `customnpcs_global`) holds the item giver counter; `roles.data.PlayerItemGiverData` is a
player attachment imported by a new `LegacyPlayerImport` section; the chunk loader uses a NeoForge `TicketController`;
the mail outbox becomes delivery-idempotent through `OutboxId` + `OutboxReceived` and drops entries only after the
player's file is written.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment; data attachments, `SavedData`, chunk ticket
controllers; JUnit 5; NeoForge GameTests.

**Spec:** `docs/superpowers/specs/2026-12-16-stage-2d6-npc-jobs-design.md` (read it first: goals, the "testable without
the GUI" list, fixed 1.12.2 bugs, non-goals, anti-goals).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`, the files
listed at the top of the spec.

## Global Constraints

- The 1.12.2 repo is the source of truth; never modify it. Copy code only from it (CC BY-NC 3.0) and the NeoForge MDK.
  No decompiled jars, no CannibalVox code. **The 1.12.2 source wins over this plan's examples; when they disagree,
  record a ruling in the ledger.**
- **Check every API in `build/moddev/artifacts/neoforge-21.11.48-sources.jar`** (extract into the scratchpad), never
  from memory. In particular: `TicketController(Identifier, LoadingValidationCallback)`,
  `TicketController.forceChunk(ServerLevel, Entity, int, int, boolean add, boolean ticking)`,
  `RegisterTicketControllersEvent`, `LoadingValidationCallback`/`TicketHelper`, `PlayerEvent.SaveToFile` (fired by
  `PlayerDataStorage.save` after the file is replaced), `IEntityExtension.getPersistentData`, `CropBlock.isMaxAge/
  getStateForAge/getBaseSeedId`, `AttachedStemBlock.FACING`, `Block.getDrops(BlockState, ServerLevel, BlockPos,
  BlockEntity)`, `ChestBlockEntity` as `Container`, `MobCategory`, `PathNavigation.createPath(double, double, double,
  int)` and `Path.getEndNode`, `ClientboundSoundPacket`, `EntityType.byString`, `Level.getDifficulty`.
- **A custom Brigadier `ArgumentType` must be registered like `NpcNameArgument`, or ops cannot join**
  (`command_tree_can_be_synced_to_clients` guards this). This plan adds no command.
- **`EntityArgument.players()` rejects UUID selectors:** tests that run commands address mock players as
  `@a[tag=<unique tag>]` and NPCs by their unique name or `@e[tag=…]`.
- **Mock GameTest players are creative.** Use `NpcCommandGameTests.survivalServerPlayer(h[, name[, uuid, messages]])`
  wherever survival matters (healer targets, item giver gifts, spawner attacker, conversation quests). **Mock players
  are not ticked** (block entities and NPCs are, so job goals run): post `PlayerTickEvent.Post` yourself for the mail
  check. `placeNewPlayer` fires `PlayerLoggedInEvent`; use `returningSurvivalPlayer` for a re-login that reloads the
  saved player file (item giver record, mail).
- **Server-wide state needs its own GameTest environment** (`TestEnvironmentDefinition`), one per test that changes it;
  two tests sharing one environment run in parallel and break each other. Here: the peaceful-difficulty spawner test
  and anything touching `customnpcs_global` replace state through their own environment; replace `SavedData` with
  `DimensionDataStorage.set` and restore it in `finally`.
- **GameTests share one level, one world folder and the server registries, and run in parallel.** Use unique NPC names
  (`GtGuardA`, `GtConvB`…), tags, quest ids, clone names and item giver ids; clean up in `finally`; assert lists and
  replies with `contains`, never counts. **Anything with a range (guard aggro, healer `Distance`, conversation 20,
  chunk loader 48, item giver 3/10, spawner 60) can see another test's player or NPC: gate it on the test's own player
  or entity** (unique names, `Availability` player-name conditions, or asserting only on the test's own entities).
- **Never assert an exact game hour or tick count:** the batch clock drifts; use windows and `succeedWhen`.
- **`player.getData(...)` creates the attachment**, so never use "attachment absent" as "not done"; record done-state
  explicitly (`LegacyImportRecord` sections, the item giver record's entries).
- **TDD:** a failing test first, watched failing for the right reason. **Every implementer's report contains the RED
  output.** **A test that passes before the change is a guard: mutation-check it and record the mutation and result in
  the ledger.** Fixture data uses real 1.12.2 ids (`minecraft:red_flower`, `minecraft:log`, `Zombie`/`entity.Zombie
  .name`, potion id 10, `customnpcs.CustomNpc`) so the upgrade is exercised.
- **Anything that pays out, spawns or chains steps gets a reentrancy check and a periodic re-check:** the item giver
  checks every cost (free slots, cooldown) in full before giving, gives, and records only after the gift succeeded; the
  spawner checks cooldown and the spawned list before each turn; the farmer holds one harvest at a time; outbox
  delivery is idempotent.
- **A click an item or NPC claims must be claimed on both sides** (client and server), or vanilla interaction also
  runs. This slice adds no new click; if a task adds one, its client branch goes to the manual list.
- Data components need persistent and network-synchronised codecs (none new here); block entity data is lossless.
  **NPC job data is lossless:** keys of other and unported jobs survive a save.
- **Never block the server thread on the network** (no `nameToIdCache().get`; names come from entities). **Imported
  time-based data counts from the import, not from 1.12.2 dates** (item giver times, `ChunkPlayerLastSeen`). **One
  unreadable legacy file must never block the other import sections** (`itemgivers` is its own section; an unreadable
  `global.dat` is logged and skipped).
- Constants until a config slice: `NpcItemRules.NPC_NAV_RANGE` 32 (exists), chunk loader 48 blocks / 600 000 ms,
  item giver 3 / 10 blocks, `Mails.OUTBOX_EXPIRE_DAYS` 90.
- The suite before this slice is **258 JUnit + 532 GameTests** and must stay green. Known flakes (re-run once and
  note): `spawn_cycle_day_respawns_by_day`, `exit_kill_loot_xp_respawn`, `standing_body_random_look_turns_head`,
  `pausing_wanderer_starts_at_1122_pace`, `exit_ranged_npc_shoots_then_switches_to_melee`,
  `wanderer_outside_range_walks_home`, `flying_wanderer_under_low_ceiling_is_unharmed`, `day_shelter_seeker_finds_shade`,
  `data_merge_moving_state_wanders`, `no_burn_under_roof`.
- New GameTests go in `src/main/java/noppes/npcs/gametest/NpcJobGameTests.java` (new, registered in `NpcGameTests`;
  arena structure `NpcCombatGameTests.ARENA`), mail tests in `NpcEconomyGameTests`, reusing the `NpcStoryGameTests`
  (`questPlayer`, `newQuest`, `objective`, `removePlayer`), `NpcEconomyGameTests` (`installDat`),
  `NpcCommandGameTests` (player helpers) and `NpcCombatGameTests` (`npc(h, dx, dz)`) helpers (widen to package-private
  where needed). Fixtures in `src/main/resources/data/customnpcs/gametest_fixture/jobs/` (`CloneText` text with NBT
  type suffixes).
- **Shell:** `set -o pipefail` in every piped command; long output to files, read the tail. The gate `$L/check.sh`
  takes several minutes: run it with a 10-minute timeout.
- **Commits:** commit locally on `master` after each task; never push. **Never run `runClient`**; client-visible checks
  go to "Manual runClient checks still owed" in `docs/PORTING_PLAN.md` (Task 11).

## Proposed rulings (for the user's approval)

1. **Scope.** In: the job framework, guard, healer, farmer, follower job (+ `NpcFollowGoal`), chunk loader,
   conversation, item giver (+ player record, import section, `global.dat` counter), spawner, NPC chat lines, the two
   2d-4 mail bugs, the 2d-5 T9 note wording. Kept as data only: bard, puppet, builder. Out: roles (2d-7), screens,
   packets, chat bubbles, NPC interact/killed/world lines, scripts. **If the slice must shrink, cut the spawner
   (Task 8) first**, then the farmer (Task 7): they are the largest and least shared. Cost if wrong: the slice grows
   or shrinks by one task per job; the spawner alone is about a fifth of the work.
2. **Jobs set by `/data merge entity` on the 1.12.2 keys, no new commands** (as 2d-5 ruling 12). Cost if wrong:
   admins type NBT until the stage 4 editors (the manual list shows the commands).
3. **Job keys on the NPC root, `NpcJob` the only selector; the root `Type` key neither read nor written; the old
   job's keys dropped at the next save after a job change (1.12.2).** Cost if wrong: 2d-7 roles must not use `Type`
   either; a job switched by mistake loses its settings, as in 1.12.2.
4. **Bard, puppet and builder keep their keys verbatim and do nothing** until stage 4 (bard music, puppet poses) and
   4/5 (builder). Cost if wrong: a bard NPC is silent until stage 4.
5. **NPC lines are chat lines now** (`<name>: <text>` to each player, 1.12.2 `formatText` substitutions, the line's
   sound to that player); bubbles in stage 4; the NPC's own interact lines are not ported, so an item giver that
   refuses says nothing. Cost if wrong: players see chat where 1.12.2 with bubbles on showed only a bubble when
   `showMessage` was off (1.12.2 passed `true` for job lines).
6. **Guard entries** keep the 1.12.2 `entity.<Name>.name` strings and also accept entity type ids; the old
   animal/mob/creeper flags convert through `MobCategory` (fixed 1.12.2 bug: they added nothing). Cost if wrong: an old
   NPC with `GuardAttackMobs` now attacks every monster but creepers, where 1.12.2 attacked none.
7. **Healer:** `PotionID` stays the 1.12.2 vanilla id (1..27 table), no new key for newer effects; applied once per
   `Speed` period. Cost if wrong: newer effects (darkness, infested…) wait for the editor.
8. **Farmer:** synchronous scan every 1200 ticks; the crop item is the first loot drop that is not the seed; the first
   chest is found (fixed 1.12.2 bug); harvesting never writes `ReturnToStart` (transient flag); the held item shows in
   the vanilla main-hand slot only. Cost if wrong: a range-32 farmer scans 65³ blocks in one tick every minute (about
   275 000 block reads); a later slice can spread it.
9. **Follower job** walks to its named leader with the new `NpcFollowGoal` (1.12.2 `EntityAIFollow`, reused by 2d-7);
   the leader is kept until removed, killed or beyond `NpcNavRange`. Cost if wrong: small behaviour drift from the
   1.12.2 drop-and-refind loop.
10. **Chunk loader:** a NeoForge `TicketController` with entity-owned ticking tickets (3×3), 48 blocks / 10 minutes of
    wall clock; tickets kept at world load and released when their NPC has not claimed them within 600 ticks; a future
    `ChunkPlayerLastSeen` read as now. Cost if wrong: an NPC unloaded at server start (outside any forced or player
    chunk) does not tick within 600 ticks, so its area unloads until a player comes near (1.12.2 kept it loaded).
11. **Conversation and item giver as 1.12.2,** with the chained item giver fixed (index 0), the item giver id assigned on
    the first server tick from `customnpcs_global`, `global.dat`'s `itemGiverId` imported, and the player record
    (`item_giver_data`, 1.12.2 keys) imported as the `itemgivers` section with every time counted from the import.
    Cost if wrong: an imported "daily" giver gives again the next game day after import, a timer giver after its
    cooldown from import.
12. **Spawner as 1.12.2,** helpers tracked by the spawner's UUID (`NpcSpawnerOwner`) instead of the session id; the
    one-by-one off-by-one and the dead-only adoption fixed; entity entries upgraded at spawn through 2d-5's
    `LegacyEntityData`. Cost if wrong: none for 1.12.2 data (helpers are never saved with the spawner).
13. **Mail outbox exactly once:** `OutboxId` per outbox mail, the player's `OutboxReceived` ids, outbox entries dropped
    on `PlayerEvent.SaveToFile`. **Outbox expiry 90 days after sending**, dropped mail logged. Cost if wrong: the
    expiry is a constant (30 would match 1.12.2's mailbox, but 2d-4 F1 chose not to expire unread outbox mail before
    login); the received-id list grows by one entry per outbox mail for 90 days.
14. **2d-5 deferred minors:** only T9 (the misleading "dropped"/"removed" prefix on kept-stack notes in
    `LegacyItems`) is taken, since this slice adds callers; the rest stay deferred. Cost if wrong: they stay open one
    more slice.
15. **Open from 2d-5 (R12), your call:** should the border block become TNT-proof (resistance 3 600 000, bedrock-like)
    instead of the 1.12.2 value 10? *Writer's recommendation: yes* — a border that an explosion removes defeats its
    purpose, and no 1.12.2 data depends on the value; it is a one-line change plus a GameTest
    (`border_survives_explosion`), added to Task 9 if approved. Cost if wrong: either explosions open borders (keep 10)
    or a border can only be removed by a player in creative (3 600 000), as with bedrock.
16. **Progress card:** server core 60 % → 65 %, overall ~21 % → ~22 % (2 × 100 % + 30 × 65 % + 44 × 2 %, over 100).
    Cost if wrong: a cosmetic estimate.

## Review Focus

1. **An item giver paying twice:** a player standing in range across many checks, two NPCs with the same
   `ItemGiverId` (a copied NPC), a full inventory, and a re-login. Task 5 `item_giver_gives_once_while_standing`,
   `item_giver_full_inventory_keeps_cooldown`, `item_giver_record_survives_relogin`.
2. **Outbox mail across a crash:** player file saved but not the outbox, and the reverse. Task 9
   `outbox_mail_not_redelivered_after_player_save`, `outbox_mail_redelivered_when_player_file_lost`.
3. **A spawner flooding the world:** cooldown, the 7-entry cap, despawn on target loss, and a reload of the spawner
   with living helpers around it. Task 8 `spawner_respects_cooldown`, `spawner_adopts_living_helpers_after_reload`.
4. **A chunk ticket outliving its NPC:** death, `/kill`, job change and a ticket whose NPC is gone at server start.
   Task 6 `chunk_loader_releases_on_removal`, `stale_ticket_released_after_start`.
5. **A guard or healer acting on the wrong side:** a guard listing `entity.Player.name` or an NPC name, a type 0
   healer effect near a hostile mob. Task 2 `guard_never_targets_players_or_npcs`, `healer_type_decides_side`.
6. **The farmer changing saved data or duplicating a harvest:** `ReturnToStart` after a harvest, one crop harvested
   once. Task 7 `farmer_keeps_return_to_start`, `farmer_harvests_once`.

---

### Task 1: Job framework, NPC lines and kept job data

**Files:**
- Create: `roles/JobType.java`, `roles/JobInterface.java` (with `NONE`), `roles/JobBard.java`, `roles/JobKept.java`
  (puppet and builder: their keys verbatim), `ai/NpcJobGoal.java`, `util/NpcLines.java`
- Modify: `entity/EntityCustomNpc.java` (`job` field, `NpcJob` load/save, the job's keys through `job.load/save` on the
  root, `rebuildGoals` adds `NpcJobGoal` unless `AIDisabled`, hooks in `reset`, killed entry, `die`, `remove`),
  `clone/LegacyCloneUpgrader.java` (`igJobInventory` items and `JobHolding` through `LegacyItems`; spawner entity
  entries marked `DataVersion` 1343), `gametest/NpcGameTests.java` (register `NpcJobGameTests`)
- Test: `gametest/NpcJobGameTests.java` (new), `src/test/java/noppes/npcs/roles/JobTypeTest.java`,
  `src/test/java/noppes/npcs/util/NpcLinesTest.java`

**Interfaces:**
- Produces:
  - `enum JobType { NONE(0), BARD(1), HEALER(2), GUARD(3), ITEM_GIVER(4), FOLLOWER(5), SPAWNER(6), CONVERSATION(7),
    CHUNK_LOADER(8), PUPPET(9), BUILDER(10), FARMER(11); static JobType byId(int); JobInterface create(EntityCustomNpc) }`
    (unknown ids → `NONE`; jobs of Tasks 2-8 return `JobKept`-like placeholders until their task replaces the factory
    entry: a placeholder keeps no keys, so each task's own round-trip test is its RED).
  - `abstract class JobInterface`: `final EntityCustomNpc npc`; `JobType type()`; `void load(ValueInput)`,
    `void save(ValueOutput)`; hooks `boolean aiShouldExecute()`, `boolean aiContinueExecute()` (default
    `aiShouldExecute()`), `void aiStartExecuting()`, `void aiUpdateTask()`, `void stop()`, `void reset()`,
    `void killed()`, `void aiDeathExecute(@Nullable Entity)`, `void delete()`, `EnumSet<Goal.Flag> goalFlags()`
    (default empty), `@Nullable LivingEntity owner()` (default null; the follower job overrides),
    `boolean blocksReturnHome()` (default false; the farmer overrides).
  - `EntityCustomNpc.job()` / `setJobType(int)` (replaces, resets on the server, `markGoalsDirty`).
  - `NpcLines.format(String text, ServerPlayer p, EntityCustomNpc npc)` (pure: `{player}`, `@p`, `@npc`, `&`→`§`) and
    `NpcLines.say(EntityCustomNpc npc, ServerPlayer p, String text, String sound)` (needs `npc.hasLineOfSight(p)`;
    blank text sends nothing; message `npc.display.getName() + ": " + formatted`; sound packet to `p` only).
- Consumes: `LegacyItems.fix`, `LegacyEntityData` (2d-5).

- [ ] **Step 1: Write the failing tests.** JUnit `JobTypeTest`: ids 0..11 map both ways, 12 and -1 → `NONE`.
  `NpcLinesTest`: `format("Hi {player}, I am @npc &aok", …)` with stub names → `"Hi Steve, I am Bob §aok"`; `@p` too.
  GameTests: `job_none_by_default` (a fresh NPC has `NONE`, no job goal); `bard_keys_round_trip` (`NpcJob:1`,
  `BardSong:"customnpcs:songs.a"`, `BardStreamer:0b`, `BardRangeData:[I;2,64,2,2,2,64,64,64]` → save keeps every key);
  `puppet_and_builder_keys_kept` (`NpcJob:9` with `PuppetHead:{…}` and the root `Puppet:{…}`, `NpcJob:10` with
  `BuildX:5, Placing:[…]` → kept verbatim); `job_change_resets_and_drops_old_keys` (bard → `NpcJob:0` → `BardSong`
  gone after save); `npc_says_line_to_player` (survival player in sight gets `GtLineA: hi Steve`; behind a wall gets
  nothing); `legacy_clone_job_items_upgraded` (a 1.12.2 clone fixture with `NpcJob:4` and `igJobInventory` holding
  `minecraft:red_flower` `Damage:0s` → the spawned NPC's saved `igJobInventory` holds `minecraft:poppy`).
- [ ] **Step 2:** `./gradlew test --tests 'noppes.npcs.roles.*' --tests noppes.npcs.util.NpcLinesTest` → FAIL (classes
  missing); the GameTests fail to compile → RED output in the report.
- [ ] **Step 3: Implement** spec goals 1, 2, 11, 12. The job goal is added at the end of the passive goals (after
  look, before the response goals) with the job's flags; `aiContinueExecute` false makes it a one-shot per start, as
  `EntityAIJob`. Record in the report what `igJobInventory` looks like in a real 1.12.2 clone (`NpcMiscInv` list).
- [ ] **Step 4:** PASS; `$L/check.sh` green (258 + new JUnit, 532 + new GameTests).
- [ ] **Step 5:** mutation: drop the kept-key copy for builder → `puppet_and_builder_keys_kept` fails; revert; ledger.
- [ ] **Step 6: Commit** "Add the NPC job framework, chat lines and kept bard, puppet and builder data".

### Task 2: Guard and healer

**Files:**
- Create: `roles/JobGuard.java`, `roles/JobHealer.java`, `roles/data/HealerSettings.java`,
  `util/LegacyEntityNames.java` (1.12.2 `EntityList` name → 1.21 id), `util/LegacyPotions.java` (1.12.2 potion id →
  `MobEffect` holder, 1..27)
- Modify: `roles/JobType.java` (factory), `ai/selector/NpcAttackSelector.java` (guard match before the faction check),
  `NpcJobGameTests`
- Test: `src/test/java/noppes/npcs/roles/HealerSettingsTest.java`, `src/test/java/noppes/npcs/util/LegacyNamesTest.java`

**Interfaces:**
- Produces: `JobGuard.matches(LivingEntity)` (false for players and `EntityCustomNpc`); `JobGuard.targets()`
  (as written); `HealerSettings` (1.12.2 fields and keys, `load(CompoundTag)`/`save()`); `JobHealer.effects()`;
  `LegacyEntityNames.idFor(String legacyName)` (`Optional<Identifier>`); `LegacyPotions.byId(int)`.

- [ ] **Step 1: Write the failing tests.** JUnit: `HealerSettingsTest` (current keys round-trip; the old form
  `HealerRange:6, HealerSpeed:4, HealerType:1b, BeaconEffects:[{Slot:10, Integer:1}]` → regeneration, range 6, speed
  10 (floor), amplifier 1, type 1); `LegacyNamesTest` (`Zombie` → `minecraft:zombie`, `PigZombie` →
  `minecraft:zombified_piglin`, `EntityHorse` → `minecraft:horse`, unknown → empty; potion 10 → regeneration, 19 →
  poison, 0 and 28 → null). GameTests (arena, survival players where it matters):
  - `guard_attacks_listed_zombie` (`GuardTargets:["entity.Zombie.name"]`, zombie 5 blocks away → NPC targets it and
    it dies within 200 ticks); `guard_accepts_entity_ids` (`["minecraft:husk"]`); `guard_ignores_unlisted`
    (a skeleton stays untargeted for 60 ticks).
  - `guard_never_targets_players_or_npcs` (Review Focus 5: `["entity.Player.name", "GtGuardOther",
    "customnpcs:customnpc"]` + a survival player and another NPC near → no target).
  - `guard_old_flags_become_entries` (`GuardAttackMobs:1b` → zombie listed, creeper not; `GuardAttackCreepers:1b` →
    creeper listed).
  - `healer_gives_regeneration_to_friend` (type 0, `Distance:6`, `Speed:20`, survival player 3 blocks away with the
    NPC's faction friendly → regeneration within 60 ticks).
  - `healer_type_decides_side` (Review Focus 5: type 0 → a zombie in range gets nothing; type 1 → the zombie gets it
    and the friendly player not; type 2 → both).
  - `healer_not_on_itself_unless_set` and `healer_skips_mobs_when_massive_and_not_possible`.
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goals 3 and 4 (name table: copy the 1.12.2
  `EntityList` names; record the source in the report). **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutations: match players in `JobGuard.matches` → `guard_never_targets_players_or_npcs` fails; flip
  the type 0/1 test → `healer_type_decides_side` fails; revert; ledger.
- [ ] **Step 6: Commit** "Port the guard and healer jobs".

### Task 3: Follower job and the follow goal

**Files:**
- Create: `roles/JobFollower.java`, `ai/movement/NpcFollowGoal.java`
- Modify: `entity/EntityCustomNpc.java` (`getOwner()` returns `job.owner()`, `followRange()` 4 while following,
  `rebuildGoals` adds `NpcFollowGoal` at priority 2), `roles/JobType.java`, `NpcJobGameTests`

**Interfaces:**
- Produces: `JobFollower.leader()`; `NpcFollowGoal(EntityCustomNpc)` (flags `MOVE`, `LOOK`; follows `npc.getOwner()`
  when not attacking and farther than `npc.followRange()`); `EntityCustomNpc.followRange()` (1.12.2: 4 with an owner,
  else `max(1, aggro - 1)`) and `teleportNear(Entity)`.

- [ ] **Step 1: Write the failing GameTests:** `follower_walks_to_named_leader` (leader `GtLeadA` 12 blocks away,
  follower `FollowingEntityName:"gtleada"` → within 200 ticks the follower is within 5 blocks of it);
  `follower_ignores_other_names`; `follower_stops_when_leader_killed` (leader killed → `leader()` null, the follower
  stands, no further move); `follower_teleports_when_no_path` (leader on a walled pillar 20 blocks away → the
  follower ends next to it); `follower_does_not_walk_home_while_following` (`ReturnToStart` on, leader walked 10 away
  → stays near the leader).
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 6. **Step 4:** `$L/check.sh` green, including the
  2c movement and return tests (the owner seam now has a non-null case).
- [ ] **Step 5:** mutation: compare names case-sensitively → `follower_walks_to_named_leader` fails; revert; ledger.
- [ ] **Step 6: Commit** "Port the follower job and the follow goal".

### Task 4: Conversation

**Files:**
- Create: `roles/JobConversation.java`
- Modify: `roles/JobType.java`, `NpcJobGameTests`

**Interfaces:**
- Consumes: `Availability` (2d-5), `NpcLines.say` (Task 1), `QuestRegistry`, `PlayerQuests.canAccept/start`.
- Produces: `JobConversation` with the 1.12.2 keys; `ConversationLine(int slot, String text, String npc, String sound,
  int delay)`.

- [ ] **Step 1: Write the failing GameTests** (unique NPC names, survival players, `ConversationDelay:20`):
  - `conversation_lines_in_order` (NPCs `GtConvA` and `GtConvB`; lines slot 0 A "one", slot 1 B "two" delay 10, slot 2
    A "three" → the player gets `GtConvA: one`, `GtConvB: two`, `GtConvA: three` in that order).
  - `conversation_waits_for_all_speakers` (B absent → no line for 80 ticks; B placed → lines start).
  - `conversation_mode_waits_for_player` (`ConversationMode:1b`, no player within range → nothing; player arrives →
    starts).
  - `conversation_availability_filters_listeners` (`ConversationAvailability` naming only player P1 → P2 in range gets
    nothing).
  - `conversation_starts_quest_at_end` (`ConversationQuest` a test quest → the available player has it active after the
    last line; a player who already finished it (non-repeatable) does not).
  - `conversation_stops_when_speaker_fights` (B attacked between lines → the remaining lines are not said).
  - `conversation_old_mode_int_loads` (`ConversationMode:1` int → mode on; saved as a boolean).
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 8. **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: say every line at once (ignore `Delay`) → `conversation_lines_in_order` fails on order
  timing; revert; ledger.
- [ ] **Step 6: Commit** "Port the conversation job".

### Task 5: Item giver, its player record and import

**Files:**
- Create: `roles/JobItemGiver.java`, `roles/data/PlayerItemGiverData.java`, `world/GlobalData.java`
- Modify: `registry/NpcAttachments.java` (`ITEM_GIVER_DATA`, `copyOnDeath`), `roles/JobType.java`,
  `quest/LegacyPlayerImport.java` (section `itemgivers`, added to `SECTIONS`), `util/LegacyWorldImport.java`
  (`global.dat` → `GlobalData.raiseTo`), `NpcJobGameTests`, `NpcEconomyGameTests` (import tests)
- Fixtures: `jobs/item_giver_clone.txt` (1.12.2 clone, `NpcJob:4`, `igJobInventory` with `minecraft:log` `Damage:1s`),
  a 1.12.2 player file with `ItemGiversList`/`ItemGiverChained`, a `global.dat` with `itemGiverId:41`

**Interfaces:**
- Produces: `GlobalData` (`SavedData` `customnpcs_global`, key `itemGiverId`; `nextItemGiverId()`, `raiseTo(int)`);
  `PlayerItemGiverData` (1.12.2 keys, `MapCodec`; `time(id)`, `setTime(id, long)`, `index(id)`, `setIndex(id, int)`,
  `isImported(id)`, `clearImported(id)`; imported marks stored as `ItemGiversImported:[I;…]`);
  `JobItemGiver.offer(ServerPlayer)` (returns whether it gave; the whole check-give-record sequence).
- Consumes: `Availability`, `NpcLines.say`, `LegacyImportRecord`.

- [ ] **Step 1: Write the failing tests** (survival players with unique names; each NPC a unique `ItemGiverId` set
  explicitly, e.g. 900001+, unless the test is about assignment):
  - `item_giver_gives_all` (method 1, two stacks → both in the inventory, one `igLines` line said);
    `item_giver_random_gives_one`; `item_giver_remaining_skips_owned`; `item_giver_not_owned_any_refuses_owner`.
  - `item_giver_chained_starts_at_first_slot` (fixed bug: slots 0..2 → first visit slot 0, next visit slot 1).
  - `item_giver_gives_once_while_standing` (Review Focus 1: timer 600 s, player stays 100 ticks → one gift; the
    recentlyChecked rule: leaves to 12 blocks and returns → still refused by the cooldown).
  - `item_giver_once_and_daily` (once: second visit refused; daily: refused the same day, given after
    `gameTime` advances a day — use the test's own environment for the day change).
  - `item_giver_full_inventory_keeps_cooldown` (Review Focus 1: inventory full → nothing given, no record; slots freed
    → given).
  - `item_giver_availability_and_sight` (a player failing the availability or behind a wall gets nothing).
  - `item_giver_id_assigned_on_first_tick` (`ItemGiverId:0` → a positive id after a tick, two NPCs different ids; in
    its own environment that replaces `customnpcs_global` and restores it).
  - `item_giver_record_survives_relogin` (Review Focus 1: gift, `returningSurvivalPlayer` re-login, revisit → refused).
  - `item_giver_import_section` (`NpcEconomyGameTests` style: the fixture player file → `itemgivers` recorded once;
    a timer giver with that id refuses at once (counts from import) and an imported daily entry becomes today);
    `item_giver_import_skips_unreadable_file_section_only` (a garbage player file → the other sections still
    recorded as before, `itemgivers` retried next login).
  - `global_dat_raises_counter` (fixture `global.dat` 41 → next id 42).
  - `exit`-style: `legacy_item_giver_clone_gives_upgraded_item` (the clone fixture → the player gets a spruce log).
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 9 (record set only after every stack was handed
  over; the free-slot count over the 36 main slots, as `CostItems`). **Step 4:** `$L/check.sh` green, including the
  2d-3/2d-4 import tests.
- [ ] **Step 5:** mutations: record before giving → `item_giver_full_inventory_keeps_cooldown` fails; chained `> 0` →
  `item_giver_chained_starts_at_first_slot` fails; revert; ledger.
- [ ] **Step 6: Commit** "Port the item giver job with its player record and import".

### Task 6: Chunk loader

**Files:**
- Create: `roles/JobChunkLoader.java`, `world/NpcChunkTickets.java` (controller, registration, validation, stale sweep)
- Modify: `CustomNpcs.java` (register the controller on `RegisterTicketControllersEvent`, the server-tick sweep),
  `entity/EntityCustomNpc.java` (release on `remove`), `roles/JobType.java`, `NpcJobGameTests`

**Interfaces:**
- Produces: `NpcChunkTickets.CONTROLLER`; `NpcChunkTickets.claim(EntityCustomNpc, Set<ChunkPos>)`,
  `release(EntityCustomNpc)`, `isForced(ServerLevel, ChunkPos)` (test helper over the ticket manager);
  `JobChunkLoader.lastSeen()`; constants `RANGE = 48`, `TIMEOUT_MILLIS = 600_000`, `STALE_TICKS = 600`.

- [ ] **Step 1: Write the failing GameTests** (the NPC placed so its 3×3 chunks lie outside other tests' areas as far
  as the arena allows; assert only the NPC's own chunks):
  - `chunk_loader_forces_3x3_after_player_seen` (no player → nothing forced; survival player within 48 → the 9 chunks
    forced within 40 ticks).
  - `chunk_loader_releases_after_timeout` (`ChunkPlayerLastSeen` set to now - 600 001 via `/data merge` and the player
    gone → released within 40 ticks).
  - `chunk_loader_follows_npc` (NPC moved 2 chunks → the old outer chunks released, the new ones forced).
  - `chunk_loader_releases_on_removal` (Review Focus 4: `discard`, kill to the killed state, and `NpcJob:0` each
    release every chunk).
  - `stale_ticket_released_after_start` (Review Focus 4: a ticket for a UUID with no NPC, made through the controller →
    gone after the sweep runs; call the sweep directly with a fake start tick).
  - `future_last_seen_reads_as_now`.
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 7. **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: skip the release on removal → `chunk_loader_releases_on_removal` fails; revert; ledger.
- [ ] **Step 6: Commit** "Port the chunk loader job on a NeoForge ticket controller".

### Task 7: Farmer

**Files:**
- Create: `roles/JobFarmer.java`
- Modify: `roles/JobType.java`, `ai/movement/NpcReturnGoal.java` (stands down while `job.blocksReturnHome()`),
  `NpcJobGameTests`

**Interfaces:**
- Produces: `JobFarmer.scanNow()` (test hook: run the scan this tick), `holding()`, `isPlucking()`.

- [ ] **Step 1: Write the failing GameTests** (farmland + crops placed inside the arena; `Range:4`; call `scanNow()`
  instead of waiting 1200 ticks):
  - `farmer_harvests_ripe_wheat_into_chest` (wheat age 7 and a chest within range, mode 1 → the crop is age 0 and the
    chest holds wheat within 300 ticks).
  - `farmer_harvests_once` (Review Focus 6: one ripe crop → exactly one harvest's items end up in the chest and the
    crop stays age 0 for the rest of the test window).
  - `farmer_leaves_unripe` (age 3 untouched).
  - `farmer_drop_and_discard_modes` (mode 2 → an item entity near the NPC; mode 0 → nothing anywhere).
  - `farmer_takes_melon_beside_stem` (attached melon stem → the melon block gone and held/stored).
  - `farmer_keeps_return_to_start` (Review Focus 6: after a harvest the saved `ReturnToStart` is unchanged and the NPC
    walks home only after it stopped carrying).
  - `farmer_without_chest_drops` (mode 1, no chest → dropped).
  - `farmer_range_round_trips` (`Range:40` → 32; `JobHolding` with a 1.12.2 item upgraded at clone spawn).
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 5. **Step 4:** `$L/check.sh` green, including the
  2c return tests.
- [ ] **Step 5:** mutation: 1.12.2's chest test (never sets a first chest) → `farmer_harvests_ripe_wheat_into_chest`
  fails; revert; ledger.
- [ ] **Step 6: Commit** "Port the farmer job".

### Task 8: Spawner

**Files:**
- Create: `roles/JobSpawner.java`, `roles/data/SpawnerSettings.java` (1.12.2 `NPCSpawnerSetting`),
  `roles/data/SpawnerEntry.java` (clone `{tab, name}` or entity compound, `count`)
- Modify: `roles/JobType.java`, `NpcJobGameTests`; a `peaceful` GameTest environment in `NpcGameTests`

**Interfaces:**
- Consumes: `CloneStore` (+ 2d-2 upgrade), `LegacyEntityData` (2d-5), `CmdClone.spawnClone`-style NPC setup.
- Produces: `JobSpawner` with the 1.12.2 keys; `SpawnerEntry.create(ServerLevel)` (`@Nullable Entity`);
  `JobSpawner.spawned(boolean dead)` (live list, test hook).

- [ ] **Step 1: Write the failing tests.** JUnit `SpawnerSettingsTest`: current keys round-trip; the "OLD in 1.12.2"
  form (`SpawnerWhenAlive`, `OffsetWhenAlive`, `DataEntitysWhenAlive`, `DespawnOnTargetLostWhenDead`) and the oldest
  form (`SpawnerDoesntDie:1b`, `SpawnerNBT1`, `SpawnerType`, `SpawnerXOffset`) load into the right set; 8 entries →
  7. GameTests (survival attacker; clone `GtSpawnHelp` written to tab 1 through `CloneStore`):
  - `spawner_spawns_helper_when_attacked` (alive set one clone entry; the player hits the spawner → within 60 ticks a
    `GtSpawnHelp` NPC exists near it, targeting the player, `SpawnCycle` 4, persistent data with the spawner's UUID).
  - `spawner_respects_cooldown` (Review Focus 3: `SpawnerCooldownSetting:4000`, helper killed at once → no new helper
    within 40 ticks; one after the cooldown).
  - `spawner_one_by_one_cycles` (fixed off-by-one: three entries A, B, C with helpers killed after each → A, B, C, A).
  - `spawner_all_spawns_every_entry`.
  - `spawner_dead_set_on_death` (killed by the player → the dead-set helper spawns targeting the player).
  - `spawner_despawns_helper_without_target` (target logs out / is removed → the helper is removed).
  - `spawner_adopts_living_helpers_after_reload` (Review Focus 3: save and reload the spawner (`saveWithoutId` +
    new entity `load`) while its helper lives → the new spawner tracks it, no second helper spawned).
  - `spawner_entity_entry_upgrades_legacy` (a 1.12.2 zombie compound marked 1343 → a zombie spawns).
  - In the `peaceful` environment: `spawner_skips_monsters_in_peaceful` (an NPC entry spawns, a zombie entry does not).
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goal 10. **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutations: adopt only dead entities (1.12.2) → `spawner_adopts_living_helpers_after_reload` fails;
  `>` instead of `>=` in the cycle → `spawner_one_by_one_cycles` fails; revert; ledger.
- [ ] **Step 6: Commit** "Port the spawner job".

### Task 9: Mail outbox exactly once and expiry; LegacyItems note wording

**Files:**
- Modify: `mail/MailOutbox.java` (`OutboxId` on add and at load, entries kept until confirmed, `confirm(UUID player,
  Set<String> ids)`, `expire(long now)`), `mail/PlayerMailData.java` (`OutboxReceived[{Id, Time}]` in its codec),
  `mail/Mails.java` (`deliverWaiting` idempotent, `onSaveToFile`, expiry in the 200-tick check and at server start,
  `OUTBOX_EXPIRE_DAYS`), `CustomNpcs.java` (register `PlayerEvent.SaveToFile`, server-start expiry),
  `util/LegacyItems.java` (T9 note wording: "kept in custom_data" instead of "dropped"/"removed" for kept stacks),
  `NpcEconomyGameTests`
- Test: `src/test/java/noppes/npcs/mail/MailOutboxTest.java`

**Interfaces:**
- Produces: `MailOutbox.waiting(UUID)` (read-only), `MailOutbox.confirm(UUID, Set<String>)`, `MailOutbox.expire(long
  nowMillis)` (returns the dropped mails for the log); `PlayerMailData.received()`; `Mails.OUTBOX_EXPIRE_DAYS = 90`.

- [ ] **Step 1: Write the failing tests.** JUnit `MailOutboxTest`: add assigns a distinct `OutboxId`; an entry loaded
  without one gets one; `confirm` drops only listed ids; `expire` drops entries older than 90 days and keeps newer.
  GameTests (survival players with fixed UUIDs, `returningSurvivalPlayer` for re-logins; the outbox replaced through
  `DimensionDataStorage.set` and restored in `finally`, in its own environment):
  - `outbox_delivers_once_at_login` (existing 2d-4 test still green).
  - `outbox_mail_not_redelivered_after_player_save` (Review Focus 2: deliver at login, save the player file
    (`PlayerList.save`), **restore the outbox to its pre-confirm copy** (simulating a crash before the level save),
    re-login → one mail, not two).
  - `outbox_mail_redelivered_when_player_file_lost` (Review Focus 2: deliver at login, do **not** save the player
    file, re-login from the old file → the mail arrives once).
  - `outbox_entry_dropped_after_player_save` (after `PlayerList.save` the outbox has no entry for the player).
  - `outbox_mail_expires_after_90_days` (an entry sent 91 days ago is gone after the check, a log line; 89 days kept).
  - `received_ids_pruned_after_expiry`.
- [ ] **Step 2:** FAIL → RED output. **Step 3: Implement** spec goals 13 and 14 and the T9 wording; if ruling 15 is
  approved, also the border resistance (3 600 000) with `border_survives_explosion` (a primed TNT beside a border →
  the border remains). **Step 4:** `$L/check.sh` green, including every 2d-4 mail test.
- [ ] **Step 5:** mutation: take (remove) the outbox entry at delivery as before → `outbox_mail_not_redelivered_after_
  player_save` fails; revert; ledger.
- [ ] **Step 6: Commit** "Deliver outbox mail exactly once and expire old outbox entries".

### Task 10: Exit test

**Files:**
- Modify: `NpcJobGameTests`

- [ ] **Step 1: Write the exit GameTest** `exit_jobs_story` (spec goal 16, one arena, one tagged survival player
  `GtExitJobs`, every NPC with a unique name): the guard (`entity.Zombie.name`) kills a zombie; the healer gives the
  player regeneration (type 0); the conversation between `GtExitA` and `GtExitB` ends by starting the test quest; the
  item giver (`once`, all) gives two stacks and refuses the second visit; the player hits the spawner and its clone
  helper targets the player; the farmer stores a ripe wheat in a chest; the follower walks to its leader; the Task 5
  1.12.2 item giver clone gives a spruce log. `finally`: remove quest, clone, NPCs and player.
- [ ] **Step 2:** run; if it passes at once (a guard over Tasks 1-9), mutation: the item giver records before giving
  and the inventory is full on the first visit → it fails; ledger.
- [ ] **Step 3:** `$L/check.sh` green. **Step 4: Commit** "Add the 2d-6 exit test".

### Task 11: Porting plan, README and progress card

**Files:**
- Modify: `docs/PORTING_PLAN.md`, `README.md`, `docs/progress.svg`

- [ ] **Step 1: `docs/PORTING_PLAN.md`:** a **2d-6 ✅** paragraph (ported parts, the approved rulings, controller
  rulings, fixed 1.12.2 bugs, review fixes, deferred minors including the 2d-4/2d-5 ones still open, mutation checks,
  test counts, flakes seen); the 2d-2 key table's "jobs stay in the file" note updated; "Next slices" updated (2d-7
  roles next); add to "Manual runClient checks still owed": NPC chat lines show as `<name>: text` with colours and
  `{player}` replaced, and their sounds play; a farmer shows the crop in its hand while carrying and swings when it
  harvests; a healer swings and looks at its target; a follower walks smoothly behind its leader and teleports with
  no visual glitch; a chunk loader keeps redstone running in its 3×3 chunks after you fly away; `/data merge entity
  @e[type=customnpcs:customnpc,limit=1,sort=nearest] {NpcJob:3,GuardTargets:["entity.Zombie.name"]}` works from chat;
  a bard NPC is silent (stage 4).
- [ ] **Step 2: `README.md`:** the progress table (server core 65 %), the "features" and "not yet" lists (jobs
  without screens; bard music, puppet, builder, roles still missing); **`docs/progress.svg`**: title and alt text
  `~22%`, main bar width `760 × 0.22 = 167`, server core bar `460 × 0.65 = 299` and `65%` (recompute both from the
  table's weights if the final rulings change the estimate).
- [ ] **Step 3:** `$L/check.sh` green. **Step 4: Commit** "Finish stage 2d-6: porting plan, README and progress".

### End of slice

- One fresh Opus reviewer reads the slice diff with the spec, this plan's Review Focus and the ledger rulings; **one
  fix wave** for Critical/Important findings, each RED → GREEN, committed.
- **Then 3 full gate runs** (`$L/check.sh`), after the fix wave, green each time (known flakes re-run once and noted).
- Final report: rulings made (with cost if wrong), deferred minors, JUnit and GameTest counts, nothing pushed.

**Executor setup:** ledger at `.superpowers/sdd/2026-12-16-stage-2d6-npc-jobs/progress.md` (write `plan-path` there);
copy `check.sh` from `.superpowers/sdd/2026-12-13-stage-2d5-items-blocks/` and change its `L=` line to
`L=.superpowers/sdd/2026-12-16-stage-2d6-npc-jobs`; `$L` above is that directory. Copy and update
`global-constraints.md`, `implementer-rules.md` and `reviewer-rules.md` from the 2d-5 ledger, adding this plan's Global
Constraints (in particular: the RED output goes in every task report; gate range-based behaviour on the test's own
player; no exact tick counts). Execution is subagent-driven with no check-ins between tasks; if a subagent dies on a
network error, re-dispatch the same task once with its brief and note it in the ledger. Order: Tasks 1-11, the final
Opus review and its single fix wave, then the 3 full gate runs, then the final report.
