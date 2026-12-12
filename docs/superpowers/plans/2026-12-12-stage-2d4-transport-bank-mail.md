# Stage 2d-4: Transport, Bank and Mail Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** the server half of transport, banks, mail and money, compatible with the 1.12.2 `customnpcs/transport.dat`,
`bank.dat`, `banks/<id>.dat` and `playerdata/` data, imported once; quests pay money and send mail; `/moneynpc` and
`/noppes transport|bank|mail`.

**Architecture:** one package per feature: `noppes.npcs.money` (`PlayerMoney`, `CmdMoney`), `noppes.npcs.transport`
(`TransportLocation`, `TransportCategory`, `TransportRegistry` SavedData, `PlayerTransportData`, `Transports` rules),
`noppes.npcs.bank` (`Bank`, `CellSettings`, `BankContents`, `BankRegistry` SavedData, `PlayerBankData`, `Banks` rules),
`noppes.npcs.mail` (`PlayerMail`, `PlayerMailData`, `MailOutbox` SavedData, `Mails` rules and 200-tick check). Models
keep their whole 1.12.2 compound (2d-3 ruling 2). `LegacyWorldImport` fills the two registries at server start;
`LegacyPlayerImport` (2d-3) gains the player sections and records them per section in `legacy_import`.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment, Brigadier, DataFixerUpper, `SavedData`, data
attachments; JUnit 5; NeoForge GameTests.

**Spec:** `docs/superpowers/specs/2026-12-12-stage-2d4-transport-bank-mail-design.md` (read it first: goals, the
"testable without the GUI" list, fixed 1.12.2 bugs, non-goals, anti-goals).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`, the files
listed at the top of the spec, plus `containers/inventories/NpcMiscInventory.java`, `NBTTags.java`
(`nbtItemStackList`, `getItemStackList`, `getBooleanList`) and `util/Util.java` (`getInventoryItemCount`,
`canRemoveItems`, `removeItem`).

## Global Constraints

- The 1.12.2 repo is the source of truth; never modify it. Copy code only from it (CC BY-NC 3.0) and the NeoForge MDK.
  No decompiled jars, no CannibalVox code.
- **Check every API in `build/moddev/artifacts/neoforge-21.11.48-sources.jar`** (extract into the scratchpad), never
  from memory. In particular: `SavedDataType` (the Neo level-aware `Factory` constructor), `DimensionDataStorage
  .computeIfAbsent/get`, `SavedData.setDirty`, `NbtIo.readCompressed(Path, NbtAccounter)`/`writeCompressed`,
  `NbtAccounter.unlimitedHeap()`, `ServerPlayer.teleport(TeleportTransition)` and `TeleportTransition`'s constructors,
  `MinecraftServer.getLevel(ResourceKey)`, `MinecraftServer.services().nameToIdCache()` (`UserNameToIdResolver`),
  `PlayerList.getPlayer(UUID)`, `PlayerEvent.PlayerLoggedInEvent`, `PlayerTickEvent.Post`, `ServerStartingEvent`,
  `AttachmentType.builder(...).serialize(MapCodec).copyOnDeath()`, `IAttachmentHolder.getExistingDataOrNull`.
- Paths: `<world>/customnpcs/` = `server.getWorldPath(LevelResource.ROOT).resolve("customnpcs")`; 1.12.2 world files
  `transport.dat`, `bank.dat` (fallback `*.dat_old`), `banks/<id>.dat`; player files under `playerdata/` as 2d-3 plus
  `playerdata/<uuid>/banks/<id>.dat`. `.dat` files are gzip NBT (`NbtIo.readCompressed`); `.json` files are the 2d-2
  `CloneText` format. Every child path goes through `NpcFiles.child`. Loading or importing never writes a 1.12.2 file.
- 1.12.2 data version **1343** (`LegacyItems.LEGACY_DATA_VERSION`); items go through `LegacyItems` (`fix`, `fixList`);
  a dropped item is logged once with the file and path.
- SavedData ids: `customnpcs_transport`, `customnpcs_banks`, `customnpcs_mail_outbox`, on the overworld (as
  `FactionRegistry`). Attachments: `player_money`, `transport_data`, `bank_data`, `mail_data`, all `copyOnDeath`,
  1.12.2 keys. No new NBT keys on the NPC.
- Balances are `long` in `0..Integer.MAX_VALUE`; a debit or credit that would leave that range is **refused**, never
  clamped (spec goal 1). Currency symbols `€` (coins) and `₱` (donations).
- Mail constants (1.12.2 defaults): delivery delay 120–300 s, deletion 30 days after arrival, checks every 200 ticks,
  `MailSendToYourself` false, coin commission 5 % (min 1 coin) for `/moneynpc pay`.
- Commands: `/noppes` subcommands gamemaster (`Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)`), `Component.literal`
  English replies, literal Brigadier errors, a `HELP` entry in `CommandNoppes`. `/moneynpc` is top-level with
  translatable replies (spec goal 13). **A custom Brigadier `ArgumentType` must be registered like `NpcNameArgument`,
  or ops cannot join** (`ClientboundCommandsPacket` throws); `command_tree_can_be_synced_to_clients` guards this. This
  plan adds none: use `IntegerArgumentType`, `StringArgumentType`, `EntityArgument`.
- **`EntityArgument.players()` rejects UUID selectors:** tests address their mock player as `@a[tag=<unique tag>]`.
- **Mock GameTest players are creative** (`makeMockServerPlayerInLevel`). Use
  `NpcCommandGameTests.survivalServerPlayer(h[, name[, uuid, messages]])` wherever survival matters (costs are skipped
  for creative players). A mock player is not ticked: post `PlayerTickEvent.Post` yourself and set `tickCount`.
  `placeNewPlayer` fires `PlayerLoggedInEvent` (so the login import and outbox delivery run).
- **Server-wide state needs its own GameTest environment** (`TestEnvironmentDefinition`), never flipped inside a test:
  tests that replace or re-import the server `TransportRegistry`/`BankRegistry` run in `customnpcs:economy_import`.
- **GameTests share one level, one world folder and the server registries, and run in parallel.** Every location,
  category, bank, player tag and name a test creates is unique to it (prefix its short name, e.g. `GtTravelA`), added
  through the registry and removed in `finally`. Fixture imports go to private registries built over a private root
  `<world>/customnpcs-gt/<test name>/`, deleted in `finally`. Lists and command replies are asserted with `contains`,
  never sizes or counts.
- **`player.getData(...)` creates the attachment**, so "absent" never means "not done": record done-state explicitly
  (`Imported1122`, the `legacy_import` sections).
- **Anything that pays out or chains steps** (mail money, ransom, mail quest start, travel, bank cells, quest rewards)
  gets a reentrancy test, and time-based state (mail arrival, expiry, outbox) a periodic re-check (200 ticks).
- **TDD:** a failing test first, watched failing for the right reason. **A test that passes before the change is a
  guard: mutation-check it and record the mutation and result in the ledger.** Fixture data must use real 1.12.2 ids
  (e.g. `minecraft:red_flower`, `minecraft:log`) so the upgrade is actually exercised.
- The suite before this slice is **197 JUnit + 393 GameTests** and must stay green. Known flakes (re-run once and
  note): `spawn_cycle_day_respawns_by_day`, `exit_kill_loot_xp_respawn`, `standing_body_random_look_turns_head`,
  `pausing_wanderer_starts_at_1122_pace`, `exit_ranged_npc_shoots_then_switches_to_melee`,
  `wanderer_outside_range_walks_home`, `flying_wanderer_under_low_ceiling_is_unharmed`, `day_shelter_seeker_finds_shade`,
  `data_merge_moving_state_wanders`.
- New GameTests go in `src/main/java/noppes/npcs/gametest/NpcEconomyGameTests.java` (registers `FUNCTIONS` and
  `IMPORT`; arena `NpcCombatGameTests.ARENA`), registered in `NpcGameTests`; it reuses the `NpcStoryGameTests` helpers
  (`privateRoot`, `copyFixture`, `installPlayerFile`, `deleteTree`, `questPlayer`, `removePlayer`, `newQuest`,
  `objective`; widen to package-private where needed). Fixtures in
  `src/main/resources/data/customnpcs/gametest_fixture/economy/`, written as `CloneText` text with NBT type suffixes;
  `.dat` fixtures are stored as `<name>.dat.json` and written gzip-compressed into the private root by the helper
  `installDat(String fixture, Path target)` (Task 2).
- **Shell:** `set -o pipefail` in every piped command; long output to files, read the tail. The gate `$L/check.sh`
  takes several minutes: run it with a 10-minute timeout.
- **Commits:** commit locally after each task; never push. Never run `runClient`; client-visible checks go to
  "Manual runClient checks still owed" in `docs/PORTING_PLAN.md` (Task 12).

## Proposed rulings (for the user's approval)

1. **Money is in this slice.** `player_money` attachment (`GameData: {Money, Donat}`), both balances `0..Integer.MAX_VALUE`,
   out-of-range payments refused. Cost if wrong: none for 1.12.2 data; a later market slice reuses it.
2. **Storage:** transport and bank definitions (and public bank contents, `PublicData`) are overworld `SavedData`;
   per-player state (money, unlocked locations, private banks, mailbox) is attachments; mail to an offline player
   waits in a `customnpcs_mail_outbox` SavedData and is delivered at login. Cost if wrong: 1.12.2 `.dat` files are
   read once and then ignored; a world backup includes `data/` (already true).
3. **World import at server start**, once, only into registries holding just the defaults (`Default` category,
   `Default Bank`); `Imported1122` records it; a registry with admin data and no import logs one warning per start and
   is not merged. Cost if wrong: a world that created transport data before copying `customnpcs/` in needs the
   SavedData deleted to import.
4. **Player import extends `LegacyPlayerImport`:** `legacy_import` becomes `{LegacyImport: long,
   LegacyImportSections: [string]}`; an attachment saved by 2d-3 (no list) reads as sections `dialogs, quests,
   factions`. New sections `money, transport, mail, banks` import at the next login, once each, under the 2d-3
   section rule. `banks` covers `playerdata/<uuid>/banks/*.dat` and the original `BankData` list, and runs even when
   the player has no `.json` file.
5. **Lossless models:** locations, banks, cell settings, bank contents and mail keep their whole compound.
6. **Transport:** `Type` 1 always open, 0 and 2 need an unlock; travel costs `Cost` coins and `CostInv` items (matched
   by item only, as 1.12.2) outside creative; dimension ids -1/0/1 → nether/overworld/end, others unusable and logged;
   a missing level charges nothing. The NPC role (range unlock, speech) waits for roles.
7. **Banks:** 1.12.2 access, open and upgrade rules (spec goal 10), upgrade cost ×n for items, coins and donations;
   no stored item is ever deleted by a rule or a settings change (hidden instead); new bank ids are `max + 1`.
8. **Mail:** `TimeWillCome` is a delay (1.12.2 stored an absolute time, so survival players never received mail;
   imported values are converted); arrival and 30-day expiry checked every 200 ticks; reading marks read before
   starting its quest; items can be taken only once the ransom is paid; returned mail goes to `SenderUUID`, else the
   sender name through the server's name cache, else is deleted with the 1.12.2 message.
   *(Superseded at execution by controller ruling T9, see `docs/PORTING_PLAN.md`: returned mail without `SenderUUID`
   no longer falls back to the name cache; it goes to an online player of that name, else stays with the reader.)*
9. **Quest rewards:** `RewardMoney` and `RewardDonat` (1.12.2 never paid donat) and a valid `QuestMail` at turn-in, in
   the 1.12.2 order. `DialogMail` gets `Mails.sendDialogMail` for stage 3/4's dialog opening; `dialog read` sends none.
10. **Commands:** `/moneynpc get|set|add|pay` ported top-level (level 0 for own `get` and `pay`, gamemaster for the
    rest, translatable replies); new gamemaster `/noppes transport list|unlock|lock|travel`, `bank list`,
    `mail list|send` with literal replies. 1.12.2 had no `/noppes` subcommand for these.
11. **Constants, not config:** mail timings, commission and currency symbols are the 1.12.2 defaults until a config
    slice.
12. **Not ported:** screens, containers, packets, mail sending cost, the transporter/banker/postman roles, the
    mailbox block, client notifications, scripting events, auction and market, bank name fix-up against known
    players, offline players in commands, the 2d-3 T2 dialog minor (stays with the stage 3/4 dialog editor), the
    `factions.dat` import.

## Review Focus

1. **A 2d-3-imported player logging in after 2d-4** (`legacy_import` saved without a section list, dialogs and quests
   already imported): money, transport, mail and banks import once; dialogs, quests and factions are not
   re-imported. Task 10 `import_after_2d3_adds_new_sections_once`.
2. **A paying rule run twice or nested** (a mail quest whose command reads the same mail; take-money twice; travel
   with a missing level): balance and inventory change once or not at all. Task 9 `read_starts_quest_once`,
   `take_money_twice_pays_once`; Task 5 `travel_to_missing_level_charges_nothing`.
3. **A bank whose settings shrink** (a cell removed, `MaxCeil` lowered below the stored slots): the items stay in the
   stored contents and come back when the settings grow again. Task 8 `shrunk_settings_keep_items`.
4. **A malformed or partial 1.12.2 file** (truncated gzip `transport.dat` with a good `.dat_old`, a `bank.dat` with a
   cell item from a missing mod, a mail with no `MailItems`): the fallback loads, one warning names the file and path,
   the rest loads. Task 4 `dat_old_fallback_loads`, Task 7 `missing_mod_cell_item_dropped_and_logged`.
5. **Mail to a player who is offline, then logs in twice:** delivered once at the first login, never twice. Task 9
   `outbox_delivers_once_at_login`.

---

### Task 1: Player money and quest money rewards

**Files:**
- Create: `src/main/java/noppes/npcs/money/PlayerMoney.java`
- Modify: `registry/NpcAttachments.java` (`PLAYER_MONEY`), `quest/PlayerQuests.java` (pay `RewardMoney`/`RewardDonat`;
  `logSkippedRewards` now logs only mail, removed in Task 9), `gametest/NpcGameTests.java`
- Create: `gametest/NpcEconomyGameTests.java`
- Test: `src/test/java/noppes/npcs/money/PlayerMoneyTest.java`

**Interfaces:**
- Produces:
  - `PlayerMoney`: `static final long MAX = Integer.MAX_VALUE`; `MapCodec<PlayerMoney> CODEC` on
    `GameData: {Money: long, Donat: long}` (other `GameData` keys ignored); `long coins()`, `long donat()`,
    `boolean addCoins(long delta)` / `boolean addDonat(long delta)` (false and unchanged if the result leaves
    `0..MAX`), `void setCoins(long)` / `setDonat(long)` (clamped, for commands and import), `boolean isEmpty()` (both 0).
  - `static PlayerMoney PlayerMoney.of(ServerPlayer p)` (= `p.getData(NpcAttachments.PLAYER_MONEY)`).

- [ ] **Step 1: Write the failing tests.** JUnit `PlayerMoneyTest`: `codec_reads_1122_game_data` (`{GameData:{Money:150L,
  Donat:7L,IsOP:1b,MarketData:[]}}` → 150 / 7; encode writes `Money` and `Donat` only); `add_refuses_out_of_range`
  (coins 10: `addCoins(-11)` false, still 10; coins `MAX-1`: `addCoins(2)` false; `addCoins(-10)` true → 0);
  `set_clamps` (`setDonat(Long.MAX_VALUE)` → `MAX`, `setCoins(-5)` → 0).
  GameTest `quest_pays_money_and_donat`: survival player, `Instant` MANUAL quest with `RewardMoney` 40 and
  `RewardDonat` 3 started and set complete with `PlayerQuests.setProgress` → coins 40, donat 3.
- [ ] **Step 2:** `./gradlew test --tests noppes.npcs.money.PlayerMoneyTest` → FAIL (class missing); the GameTest fails
  (0 coins).
- [ ] **Step 3: Implement** `PlayerMoney`, the attachment, and in `PlayerQuests.giveRewardsAndFinish` add coins then
  donat right after XP (1.12.2 order); a refused credit logs one warning with player and quest.
- [ ] **Step 4:** PASS; `$L/check.sh` green.
- [ ] **Step 5: Commit** "Add player money and pay quest money rewards".

### Task 2: Legacy `.dat` reading and the economy fixture helpers

**Files:**
- Modify: `util/NpcFiles.java`, `util/LegacyItems.java`, `gametest/NpcStoryGameTests.java` (widen helpers),
  `gametest/NpcEconomyGameTests.java`
- Test: `src/test/java/noppes/npcs/util/NpcFilesTest.java`, `src/test/java/noppes/npcs/util/LegacyItemsTest.java` (if
  `LegacyItems` needs registries, move that case to a GameTest)

**Interfaces:**
- Produces:
  - `static Optional<CompoundTag> NpcFiles.readLegacyDat(Path file)`: `NbtIo.readCompressed(file,
    NbtAccounter.unlimitedHeap())`; on a missing or unreadable file tries `<file>_old` (1.12.2 `.dat_old`); logs which
    one was used when it falls back; empty if neither reads.
  - `void LegacyItems.fixInventory(CompoundTag holder, String where, List<String> dropped)`: fixes
    `holder.NpcMiscInv[]` in place (the 1.12.2 `NpcMiscInventory.save` shape).
  - GameTest helper `static void NpcEconomyGameTests.installDat(String fixture, Path target)`: parses
    `economy/<fixture>.dat.json` with `CloneText` and writes it with `NbtIo.writeCompressed`.

- [ ] **Step 1: Write the failing tests** (`NpcFilesTest`, `@TempDir`): `read_legacy_dat_round_trip` (write a gzip
  compound, read it back equal); `dat_old_used_when_main_is_corrupt` (main = 10 random bytes, `_old` valid → the
  `_old` compound); `missing_dat_is_empty`.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** PASS, `$L/check.sh` green.
- [ ] **Step 5: Commit** "Read 1.12.2 gzip .dat files with their _old fallback".

### Task 3: Transport model and registry

**Files:**
- Create: `transport/{TransportLocation,TransportCategory,TransportRegistry}.java`
- Test: `src/test/java/noppes/npcs/transport/TransportRegistryTest.java`

**Interfaces:**
- Produces:
  - `TransportLocation`: over its compound: `int id()`, `String name()`, `int type()` (0/1/2), `boolean isDefault()`
    (`type == 1`), `int dimension()` (1.12.2 int), `BlockPos pos()` (from the doubles), `long cost()`, `float yaw()`,
    `float pitch()`, `@Nullable UUID npc()`, `ListTag costItems()` (`CostInv.NpcMiscInv`); setters for name, type, pos,
    dimension; `CompoundTag save()`; `static Optional<ResourceKey<Level>> level(int dimension)` (-1/0/1 → nether,
    overworld, end; else empty).
  - `TransportCategory(int id, String title)` (`""` → `Default`), `SortedMap<Integer, TransportLocation> locations()`.
  - `TransportRegistry extends SavedData`: `TYPE` (`customnpcs_transport`), `CODEC` over the `transport.dat` shape plus
    optional `Imported1122: long`; `static TransportRegistry get(MinecraftServer)`; a new registry has category 1
    `Default`; `@Nullable TransportLocation location(int id)`, `@Nullable TransportLocation byName(String)` (ignoring
    case), `Collection<TransportCategory> categories()`, `@Nullable TransportCategory category(int id)`,
    `TransportCategory saveCategory(int id, String title)` (id < 0 → `max + 1`), `TransportLocation saveLocation(int
    categoryId, TransportLocation loc)` (id < 0 → `++lastID`, computed from the largest id when `lastID` is 0; a name
    taken by another location gets `_` appended until free, 1.12.2; moving categories removes it from the old one),
    `boolean removeLocation(int id)`, `boolean removeCategory(int id)` (refused when it is the last category, 1.12.2),
    `boolean holdsOnlyDefaults()`, `OptionalLong imported1122()`, `void markImported(long)`; every change `setDirty()`.

- [ ] **Step 1: Write the failing tests** (`TransportRegistryTest`, plain codec round trips with `NbtOps`, no items):
  - `loads_1122_shape`: `{lastID:7, NPCTransportCategories:[{CategoryId:2, CategoryTitle:"Towns", CategoryLocations:
    [{Id:7, Name:"Port", Type:1, Dimension:-1, PosX:10.0d, PosY:64.0d, PosZ:-3.0d, Cost:25L, PlayerYaw:90.0f,
    PlayerPitch:10.0f, Extra:"kept"}]}]}` → location 7 in category 2, default, pos (10,64,-3), cost 25, level nether;
    encoding gives back `Extra`.
  - `new_registry_has_default_category`: category 1 `Default`; `holdsOnlyDefaults()` true; after `saveLocation` false.
  - `save_allocates_ids_and_unique_names`: after loading `lastID` 7, a new location gets 8; a second location named
    `port` becomes `port_` (case-insensitive taken check); renaming 8 to its own name keeps it.
  - `remove_last_category_refused`; `move_between_categories` (saving 7 into category 1 removes it from 2).
  - `unknown_dimension_is_unusable`: `level(7)` empty; `level(0)` overworld.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** PASS, `$L/check.sh` green.
- [ ] **Step 5: Commit** "Port the transport locations and their registry".

### Task 4: 1.12.2 world import for transport

**Files:**
- Create: `util/LegacyWorldImport.java`; fixture `economy/transport.dat.json` (category 2 `Towns`: location 9001
  `GtPort` type 1 at (2, 1, 2) overworld, `Cost` 5, `CostInv` 2× `minecraft:log` (1.12.2, → `minecraft:oak_log`);
  location 9002 `GtCave` type 0 dimension -1; location 9003 `GtModded` dimension 7, `CostInv` one `othermod:coin`)
- Modify: `CustomNpcs.java` (`ServerStartingEvent` → `LegacyWorldImport.run(server)`), `NpcEconomyGameTests`,
  `NpcGameTests` (`IMPORT` register in environment `customnpcs:economy_import`)

**Interfaces:**
- Consumes: `NpcFiles.readLegacyDat`, `LegacyItems.fixInventory` (Task 2), `TransportRegistry` (Task 3).
- Produces: `static void LegacyWorldImport.run(MinecraftServer)`; `static boolean LegacyWorldImport.importTransport(
  TransportRegistry target, Path customnpcsRoot, HolderLookup.Provider)` (ruling 3: imports when `imported1122()` is
  empty and the file reads; refuses with one warning when the registry does not hold only defaults; marks the time;
  logs each dropped item `transport <id>: dropped <what>` and each unusable dimension).

- [ ] **Step 1: Write the failing GameTests** (private registry `new TransportRegistry()` over a private root):
  - `transport_dat_imports_with_items_upgraded`: 9001 exists with 2 oak logs in `costItems()`, 9003's coin is gone and
    logged; the fixture file is byte-identical afterwards.
  - `dat_old_fallback_loads` (Review Focus 4): `transport.dat` corrupt, `transport.dat_old` = the fixture → imported.
  - `import_runs_once`: second call returns false and changes nothing.
  - `import_refused_over_admin_data`: registry with a saved location → returns false, nothing imported, not marked.
  - In `IMPORT`: `server_start_imports_transport` — copy the fixture to `<world>/customnpcs/transport.dat`, replace
    the server registry with a fresh one (`DimensionDataStorage.set`), call `LegacyWorldImport.run(server)`, assert
    9001 present; `finally` restore the previous registry and delete the file.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: skip `fixInventory` on `CostInv` → `transport_dat_imports_with_items_upgraded` fails;
  revert; ledger.
- [ ] **Step 6: Commit** "Import the 1.12.2 transport.dat once at server start".

### Task 5: Unlocking and travelling

**Files:**
- Create: `transport/PlayerTransportData.java`, `transport/Transports.java`
- Modify: `NpcAttachments` (`TRANSPORT_DATA`), `en_us.json` (keys below) and `LangTest`, `NpcEconomyGameTests`

**Interfaces:**
- Consumes: `TransportRegistry`, `PlayerMoney` (Task 1), `PlayerQuests.compareItems` (2d-3) is **not** used (item-only
  match, ruling 6).
- Produces:
  - `PlayerTransportData`: `MapCodec CODEC` on `TransportData: [{Transport: int}]`; `boolean has(int)`, `boolean
    add(int)`, `boolean remove(int)`, `Set<Integer> ids()`, `boolean isEmpty()`.
  - `Transports`: `static boolean unlock(ServerPlayer, int locationId)` (true if newly added; unknown id → false);
    `static TravelResult travel(ServerPlayer, int locationId)` with `enum TravelResult {TRAVELLED, UNKNOWN, LOCKED,
    NO_LEVEL, NO_MONEY, NO_ITEMS}`: checks in that order, takes coins then items only when all pass (creative: none),
    teleports with `TeleportTransition` to the location's level, position, yaw and pitch; sends `transporter.go.way`
    on success, `transporter.hover.not.money` / `transporter.hover.not.item` on those refusals.
  - Lang keys (1.12.2 text, `§c` fix): `transporter.go.way`, `transporter.hover.not.money`, `transporter.hover.not.item`,
    `transporter.unlock`.

- [ ] **Step 1: Write the failing tests.** JUnit: `transport_data_round_trips`. GameTests (survival player; locations
  saved into the server registry under a unique category, removed in `finally`):
  - `travel_pays_and_teleports`: location type 0 at the arena (relative 4,1,4), `Cost` 5, `CostInv` 2 dirt, unlocked;
    player has 8 coins and 3 dirt → `TRAVELLED`, at the position, coins 3, dirt 1, yaw as set.
  - `travel_locked_refused`: type 0 not unlocked → `LOCKED`; type 1 not unlocked → `TRAVELLED`.
  - `travel_short_of_money_or_items_takes_nothing`: 4 coins → `NO_MONEY`, coins 4 and dirt 3; 8 coins, 1 dirt →
    `NO_ITEMS`, coins 8.
  - `travel_to_missing_level_charges_nothing` (Review Focus 2): dimension 7 → `NO_LEVEL`, nothing taken.
  - `creative_travel_is_free`: creative mock player, coins 0 → `TRAVELLED`.
  - `travel_across_dimensions`: location in the nether (dimension -1) → the player's level is the nether. If the mock
    player cannot change level, record it in the ledger and move this check to the manual list (Task 12).
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: charge before the level check → `travel_to_missing_level_charges_nothing` fails; revert;
  ledger.
- [ ] **Step 6: Commit** "Unlock transport locations and travel to them".

### Task 6: Bank model and registry

**Files:**
- Create: `bank/{Bank,CellSettings,BankContents,BankRegistry}.java`
- Test: `src/test/java/noppes/npcs/bank/BankRegistryTest.java`

**Interfaces:**
- Produces:
  - `CellSettings` over a `BankCells[]` compound: `int startSlots()` (`StartCeil`), `int maxSlots()` (`MaxCeil`, ≤ 198),
    `CompoundTag openItem()` / `upgradeItem()` (raw, may be empty), `int openMoney()`, `openDonat()`, `upgradeMoney()`,
    `upgradeDonat()`, `boolean free()`.
  - `Bank`: `int id()`, `String name()` (`Username`), `boolean isPublic()`, `isWhiteList()`, `isChanging()`,
    `String owner()`, `List<String> access()`, `List<CellSettings> cells()`; `static Bank load(CompoundTag)` reading
    the three 1.12.2 forms (spec goal 3; original form: one cell per currency slot of `MaxSlots`, start 27, max 54 if
    it has an upgrade item else 27, upgrade count 1, 1.12.2 `Bank.load`); `CompoundTag save()` (current form, unknown
    keys kept); `static Bank createDefault(int id)` (1.12.2 constructor: cell 0 start 27 max 54 upgrade 1 gold ingot;
    cell 1 start 9 max 27 open 1 diamond upgrade 2 gold ingots; name `Default Bank`).
  - `BankContents` over `{id, cells: [{ceil, slots, NpcMiscInv}]}` (`ceils` read too): `int bankId()`, `int
    slots(int cell)` (0 = locked), `void setSlots(int cell, int slots)`, `ListTag items(int cell)`, `CompoundTag
    save()`, `boolean isEmpty()`. Never drops a cell or an item (ruling 7).
  - `BankRegistry extends SavedData`: `TYPE` (`customnpcs_banks`), `CODEC` on `{Data: [bank], PublicData: [contents],
    Imported1122?: long}`; a new registry holds `createDefault(0)`; `@Nullable Bank bank(int)`, `Collection<Bank>
    banks()`, `Bank save(Bank)` (id < 0 → `max + 1`, names made unique with `_`), `boolean remove(int)` (keeps its
    `PublicData`), `BankContents publicContents(int bankId)` (created on first use), `holdsOnlyDefaults()`,
    `imported1122()`, `markImported(long)`.

- [ ] **Step 1: Write the failing tests** (`BankRegistryTest`, no items: currency compounds compared raw):
  - `loads_current_form`: a hand-written `BankCells` bank (public, whitelist, owner `Alex`, access `[Bo]`, two cells
    with every key) loads those values and saves back equal, with an unknown key kept.
  - `loads_bankceils_form`: the same under `BankCeils` → same cells; saving writes `BankCells`.
  - `loads_original_form`: `{BankID:3, Username:"Old", StartSlots:1, MaxSlots:2, BankCurrency:{NpcMiscInv:[{Slot:0b,
    id:"minecraft:emerald",Count:1b,Damage:0s}]}, BankUpgrade:{NpcMiscInv:[{Slot:0b,id:"minecraft:gold_ingot",Count:4b,
    Damage:0s}]}}` → two cells; cell 0 open item emerald, upgrade gold count 1, start 27, max 54; cell 1 max 27.
  - `new_registry_has_default_bank`; `ids_never_reused`: banks 0 and 1, remove 1, save new → id 2.
  - `contents_round_trip_and_old_key`: `{id:0, ceils:[{ceil:1, slots:9, NpcMiscInv:[...]}]}` → `slots(1)` 9; save
    writes `cells`.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** PASS, `$L/check.sh` green.
- [ ] **Step 5: Commit** "Port the bank definitions and contents".

### Task 7: 1.12.2 world import for banks

**Files:**
- Modify: `util/LegacyWorldImport.java`, `NpcEconomyGameTests`
- Fixtures: `economy/bank.dat.json` (bank 9001 `GtVault` current form, public, cell 0 `CeilCurrency`
  `minecraft:red_flower` (→ poppy), cell 1 `CeilUpgrade` `othermod:coin`), `economy/bank_original.dat.json` (the
  original form, bank 9002), `economy/banks/9001.dat.json` (public contents: cell 0, 27 slots, slot 4 = 3×
  `minecraft:log`)

**Interfaces:**
- Produces: `static boolean LegacyWorldImport.importBanks(BankRegistry target, Path customnpcsRoot,
  HolderLookup.Provider)` (ruling 3; items upgraded: `CeilCurrency`, `CeilUpgrade`, `BankCurrency.NpcMiscInv[]`,
  `BankUpgrade.NpcMiscInv[]`, public `cells[].NpcMiscInv[]`; each public file `banks/<id>.dat` read only for a bank id
  in `bank.dat`, path through `NpcFiles.child`); `run(server)` calls it too.

- [ ] **Step 1: Write the failing GameTests** (private registry and root):
  - `bank_dat_imports_with_items_upgraded`: bank 9001 cell 0 open item decodes as poppy; its public contents slot 4
    = 3 oak logs; the files are byte-identical afterwards.
  - `missing_mod_cell_item_dropped_and_logged` (Review Focus 4): 9001 cell 1 upgrade item is empty, the rest loaded.
  - `original_bank_form_imports`: with `bank_original.dat` as `bank.dat`, bank 9002 has two cells.
  - `bank_import_runs_once_and_not_over_admin_data` (as Task 4's two tests, for banks).
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: skip the public `banks/<id>.dat` read → `bank_dat_imports_with_items_upgraded` fails;
  revert; ledger.
- [ ] **Step 6: Commit** "Import the 1.12.2 bank.dat and public bank contents".

### Task 8: Bank rules

**Files:**
- Create: `bank/PlayerBankData.java`, `bank/Banks.java`
- Modify: `NpcAttachments` (`BANK_DATA`), `en_us.json` + `LangTest` (`message.bank.not.access`, `bank.hover.changed.false`,
  `hover.operation.not.items`, `hover.operation.not.money`, `hover.operation.not.donat`, 1.12.2 text),
  `NpcEconomyGameTests`

**Interfaces:**
- Consumes: `BankRegistry`, `BankContents`, `CellSettings` (Task 6), `PlayerMoney` (Task 1).
- Produces:
  - `PlayerBankData`: `MapCodec CODEC` on `BankData: [<contents>]`; `BankContents get(int bankId)` (created on use),
    `boolean isEmpty()`, `Collection<BankContents> all()`, `void put(BankContents)`.
  - `Banks`: `static boolean canAccess(ServerPlayer, Bank)` (spec goal 10, names compared ignoring case); `static
    BankContents contents(ServerPlayer, Bank)`; `static CellResult openCell(ServerPlayer, Bank, int cell)` and `static
    CellResult upgradeCell(ServerPlayer, Bank, int cell, int slots)` with `enum CellResult {DONE, NO_ACCESS, NOT_OWNER,
    NO_SUCH_CELL, ALREADY_OPEN, PREVIOUS_NOT_DONE, NOT_OPEN, FULL, NO_ITEMS, NO_MONEY, NO_DONAT}` (costs checked in full
    before any is taken; creative skips costs and the previous-cell rule; upgrade grows by at most `max - current`
    and charges for the slots actually added); `static int visibleSlots(Bank, BankContents, int cell)` (min of stored
    slots and the cell's max; 0 for a cell not in the settings).

- [ ] **Step 1: Write the failing tests.** JUnit: `bank_data_round_trips`. GameTests (survival player; a bank saved into
  the server registry with a unique name, removed in `finally`):
  - `open_first_cell_pays_and_starts_at_start_slots`: cell 0 open cost 1 diamond + 10 coins → `DONE`, slots 27, the
    diamond and coins gone; repeat → `ALREADY_OPEN`, nothing taken.
  - `open_needs_previous_full_or_free`: cell 1 before cell 0 is full → `PREVIOUS_NOT_DONE`; with cell 0 `Free` →
    `DONE`.
  - `upgrade_charges_per_slot_and_stops_at_max`: start 27 max 30, upgrade item 1 gold, money 2: `upgradeCell(…, 5)`
    with 5 gold and 10 coins → slots 30, 3 gold and 6 coins taken; again → `FULL`.
  - `upgrade_short_takes_nothing`: 1 gold for 2 slots → `NO_ITEMS`, gold and coins unchanged.
  - `public_bank_shared_and_access_list`: public whitelist `[GtBankA]`: player `GtBankA` writes an item into
    `contents(...)`, player `GtBankB` → `canAccess` false; with blacklist → true and sees the same item.
  - `only_owner_opens_public_cells`: owner `GtOwner`, another player → `NOT_OWNER`.
  - `shrunk_settings_keep_items` (Review Focus 3): stored slots 30 with an item in slot 29; settings max lowered to 27
    → `visibleSlots` 27 and the item still in `items(cell)`; max back to 30 → visible again; a cell removed from the
    settings keeps its stored items.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: take the upgrade items only when the open item is set (the 1.12.2 bug) →
  `upgrade_charges_per_slot_and_stops_at_max` fails; revert; ledger.
- [ ] **Step 6: Commit** "Run bank access, cell opening and upgrades on the server".

### Task 9: Mail, outbox and quest mail

**Files:**
- Create: `mail/{PlayerMail,PlayerMailData,MailOutbox,Mails}.java`
- Modify: `NpcAttachments` (`MAIL_DATA`), `quest/PlayerQuests.java` (send `QuestMail`; remove `logSkippedRewards`),
  `CustomNpcs` (register `Mails` on `NeoForge.EVENT_BUS`), `en_us.json` + `LangTest` (`mailbox.returned`,
  `mailbox.error.return.player`), `NpcEconomyGameTests`
- Test: `src/test/java/noppes/npcs/mail/PlayerMailTest.java`

**Interfaces:**
- Consumes: `PlayerMoney` (Task 1), `PlayerQuests.start`, `QuestRegistry` (2d-3), `Dialog.save()` (2d-3).
- Produces:
  - `PlayerMail` over its compound: `subject()`, `sender()`, `@Nullable UUID senderUuid()` (`SenderUUID`), `pages()`,
    `boolean read()`, `returned()`, `long receivedAt()` (`TimeWhenReceived`), `long delay()` (`TimeWillCome`), `int
    questId()` (`MailQuest`, -1), `ListTag items()` (`MailItems`), `int money()`, `donat()`, `ransom()`, setters, `boolean
    isValid()` (subject, sender and a non-empty `Message`), `PlayerMail copy()`, `CompoundTag save()`; `static long
    delayFromLegacy(long received, long willCome)` (`willCome > received` → `willCome - received`, else unchanged).
  - `PlayerMailData`: `MapCodec CODEC` on `MailData: [mail]`; `List<PlayerMail> mails()`, `@Nullable PlayerMail
    get(long receivedAt)`, `void add(PlayerMail)` (decrements `receivedAt` until unique), `boolean isEmpty()`.
  - `MailOutbox extends SavedData` (`customnpcs_mail_outbox`, `{Outbox: [{UUID: string, MailData: [mail]}]}`):
    `void add(UUID, PlayerMail)`, `List<PlayerMail> take(UUID)` (removes them).
  - `Mails`: `static void send(MinecraftServer, UUID to, PlayerMail mail, RandomSource)` (copy, stamp now and a delay
    of 120–300 s; online → mailbox, else outbox); `static boolean arrived(PlayerMail, long now, boolean creative)`;
    `static void sendDialogMail(ServerPlayer, Dialog)` (valid `DialogMail` only); `static boolean read(ServerPlayer,
    long id)` (arrived and unread → mark read, then start `MailQuest` with `force` false; false otherwise);
    `static boolean takeMoney(ServerPlayer, long id)`; `static boolean payRansom(ServerPlayer, long id)`; `static
    boolean canTakeItems(PlayerMail)` (`ransom == 0`); `static boolean returnToSender(ServerPlayer, long id)`; `static
    int delete(ServerPlayer, DeleteMode mode, long id)` with `enum DeleteMode {ONE, READ, ALL}`; event handlers
    `onLogin(PlayerLoggedInEvent)` (outbox → mailbox, after the legacy import) and `onPlayerTick(PlayerTickEvent.Post)`
    (every 200 ticks: drop mail more than 30 days past arrival; outbox re-check).

- [ ] **Step 1: Write the failing tests.** JUnit `PlayerMailTest`: `loads_1122_mail` (every key, unknown key kept);
  `legacy_absolute_delay_converted` (`delayFromLegacy(1000, 151000)` → 150000; `(1000, 150000)` → 150000 unchanged);
  `ids_unique_in_mailbox` (two adds with the same `receivedAt` → different ids); `arrival` (`arrived` false before
  the delay, true at it, true at once for creative). GameTests:
  - `quest_mail_delivered_at_turn_in`: `Instant` quest with a valid `QuestMail` → the player's mailbox has it; an
    invalid one (no `Message`) → nothing.
  - `dialog_mail_sent_by_hook`: `sendDialogMail` with a dialog whose `DialogMail` is valid → delivered; `dialog read`
    command alone → not delivered.
  - `read_starts_quest_once` (Review Focus 2): arrived mail whose `MailQuest` is a `REPEATABLE` quest → `read` true,
    quest active, mail read; `quest finish` the quest; `read` again → false and the quest is not active again (a
    second start would succeed for a repeatable quest, so only the read flag stops it).
  - `unarrived_mail_cannot_be_read`: survival player, fresh mail → `read` false.
  - `take_money_twice_pays_once` (Review Focus 2): mail `Money` 30 → coins 30, mail money 0; again → false, coins 30;
    coins at `MAX - 10` → refused, mail keeps 30.
  - `ransom_blocks_items_until_paid`: `Ransom` 20, coins 15 → `payRansom` false, `canTakeItems` false; coins 25 → true,
    coins 5, `canTakeItems` true.
  - `return_to_sender`: two players; B returns A's mail → A's mailbox has it unread, sender suffixed, ransom 0; with an
    unknown sender UUID and name → deleted and `mailbox.error.return.player` sent.
  - `delete_modes`: three mails, one read: `READ` removes 1, `ALL` the rest.
  - `outbox_delivers_once_at_login` (Review Focus 5): `send` to a random UUID with nobody online → outbox; a player
    with that UUID logs in (`survivalServerPlayer(h, name, uuid, …)`) → mailbox has it, outbox empty; remove and log in
    again → still one mail.
  - `expired_mail_removed_on_check`: mail arrived 31 days ago, `tickCount` set to a multiple of 200 and a
    `PlayerTickEvent.Post` posted → removed; 29 days → kept.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green.
- [ ] **Step 5:** mutation: drop the "already read" check in `read` → `read_starts_quest_once` fails; revert; ledger.
- [ ] **Step 6: Commit** "Deliver mail on the server and send quest mail".

### Task 10: 1.12.2 player import of money, transport, mail and banks

**Files:**
- Modify: `quest/LegacyPlayerImport.java`, `registry/NpcAttachments.java` (`LEGACY_IMPORT` becomes
  `AttachmentType<LegacyImportRecord>`), `NpcEconomyGameTests`
- Create: `quest/LegacyImportRecord.java`; fixtures `economy/playerdata/<fixed uuid>/GtLegacyBuyer.json` (`GameData
  {Money:120L, Donat:4L}`, `TransportData [{Transport:9002}]`, `MailData` one mail with a 1.12.2 `minecraft:red_flower`
  item and an absolute `TimeWillCome`, `DialogData`/`QuestData` as 2d-3), `.../<fixed uuid>/banks/0.dat.json` (cell 0,
  27 slots, 2× `minecraft:log`), `economy/playerdata/<second uuid>.json` (original `BankData` list for bank 0:
  `unlockedCeils 0`, `UpdatedSlots [{Slot:0, Boolean:1b}]` — confirm the entry keys in `NBTTags.getBooleanList` —,
  `BankInv [{Slot:0, BankItems{NpcMiscInv:[3× minecraft:planks]}}]`)

**Interfaces:**
- Consumes: Tasks 1, 5, 8, 9 attachments and codecs; `NpcFiles.readLegacyDat`, `LegacyItems` (Task 2).
- Produces:
  - `record LegacyImportRecord(long time, Set<String> sections)` with `MapCodec CODEC` on `{LegacyImport: long,
    LegacyImportSections?: [string]}`; a missing list decodes as `{dialogs, quests, factions}` (ruling 4).
  - `LegacyPlayerImport.importIfNew` keeps its signature; it now runs every section not in the record (`dialogs`,
    `quests`, `factions`, `money`, `transport`, `mail`, `banks`), records the sections it handled, and runs the
    `banks` section from `<uuid>/banks/*.dat` even with no `.json`. Mail `TimeWillCome` converted with
    `PlayerMail.delayFromLegacy`; `MailItems[]`, private `cells[].NpcMiscInv[]` and original `BankInv[].BankItems
    .NpcMiscInv[]` upgraded; original contents become `BankContents` (cell n open iff `Slot` ≤ `unlockedCeils`,
    54 slots if upgraded else 27, 1.12.2 `PlayerBankData.load`); a private bank file for a bank id the registry lacks is
    kept in `bank_data` (shown when that bank exists).

- [ ] **Step 1: Write the failing tests** (fresh random-UUID players, files copied to a private root, as 2d-3):
  - `import_fills_economy_attachments`: coins 120, donat 4, location 9002 unlocked, one mail with a poppy and a delay
    of (`TimeWillCome − TimeWhenReceived`), bank 0 cell 0 with 2 oak logs; files byte-identical.
  - `original_bank_list_imports`: the second-UUID player → bank 0 cell 0, 54 slots, 3 oak planks.
  - `import_after_2d3_adds_new_sections_once` (Review Focus 1): a player whose `legacy_import` is set as 2d-3 saved
    it (`{LegacyImport: 5L}` decoded through the codec) and who holds a read dialog not in the file: login import →
    money, transport, mail, banks imported, dialogs unchanged; record has all seven sections; second import → false.
  - `economy_sections_keep_player_data`: a player with 7 coins before import keeps 7; their mail still imports.
  - `banks_import_without_json`: only `<uuid>/banks/0.dat` present → bank contents imported, record has `banks`.
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green, including the 2d-3 import tests.
- [ ] **Step 5:** mutation: decode a missing section list as empty → `import_after_2d3_adds_new_sections_once` fails
  (dialogs re-imported); revert; ledger. Mutation: skip `delayFromLegacy` → `import_fills_economy_attachments` fails;
  revert; ledger.
- [ ] **Step 6: Commit** "Import 1.12.2 money, transport, mail and banks per player".

### Task 11: `/moneynpc` and `/noppes transport|bank|mail`

**Files:**
- Create: `money/CmdMoney.java`, `command/CmdTransport.java`, `command/CmdBank.java`, `command/CmdMail.java`
- Modify: `CustomNpcs.java` (register `/moneynpc` on `RegisterCommandsEvent`), `CommandNoppes` (attach and `HELP`
  entries: `transport: Transport operations` with `list`, `unlock`, `lock`, `travel`; `bank: Bank operations` with
  `list`; `mail: Mail operations` with `list`, `send`), `en_us.json` + `LangTest` (the 14 `command.money.*` keys,
  1.12.2 text), `NpcEconomyGameTests`

**Interfaces:**
- Consumes: Tasks 1, 3, 5, 6, 9.
- Produces: `CmdMoney.register(CommandDispatcher<CommandSourceStack>)`, `CmdTransport.build()`, `CmdBank.build()`,
  `CmdMail.build()`.

Semantics. `/moneynpc`: `get <money|donat>` → own balance (`command.money.get.money|donat`, args balance and symbol;
players only); `get <money|donat> <player>` (gamemaster) → `...player` variant; `set|add <money|donat> <players>
<value>` (gamemaster, value `0..MAX`) → `...player` reply to the source and the plain one to the player (refused
overflow on `add` → error `Balance would exceed <MAX>`); `pay <player> <value>` (level 0, players only, not oneself →
`argument.entity.selector.not_allowed` error as 1.12.2) charges `value + max(value × 5 / 100, 1)` outside creative,
`command.money.not.balance.1` error when short, refused when the recipient would overflow.
`/noppes transport list [<category>]` → `--- Transport ---`, one line `<id>: <category>/<name> <type> <dimension>
<x> <y> <z>` per location sorted by id, then `------------------------------------`; unknown category → `Unknown
transport category "<c>"`. `<location>` is an id or a name (`StringArgumentType.string()`, suggestions both); unknown
→ `Unknown transport location "<arg>"`. `unlock|lock <players> <location>` → `Player "<name>" unlocked|locked
location <id>`. `travel <players> <location>` → `Player "<name>" travelled to <id>` or `Player "<name>" could not
travel to <id>: <result>`. `/noppes bank list` → `<id>: <name> (public|private, <n> cells)`. `/noppes mail list
<player>` → `<id>: "<subject>" from <sender> (read|unread|on its way)`; `mail send <players> <subject> <text>`
(`text` greedy) → delivered with the source's name as sender and one page, `Mail sent to "<name>"`.

- [ ] **Step 1: Write the failing GameTests:** `money_get_set_add`; `money_pay_takes_commission` (A has 100, pays B 40
  → A 58, B 40); `money_pay_short_is_an_error`; `money_pay_self_refused`; `money_set_needs_gamemaster` (level 0 fails,
  own `get` works); `transport_list_shows_location` (`contains`); `transport_unlock_lock_travel`;
  `transport_unknown_is_an_error`; `bank_list_shows_bank`; `mail_send_and_list` (survival recipient: listed `on its
  way`); `economy_commands_need_gamemaster` (`help transport|bank|mail` list their subcommands).
- [ ] **Step 2:** FAIL. **Step 3: Implement.** **Step 4:** `$L/check.sh` green, incl. `command_tree_can_be_synced_to_clients`.
- [ ] **Step 5: Commit** "Port /moneynpc and add /noppes transport, bank and mail".

### Task 12: Exit test and porting plan

**Files:**
- Modify: `NpcEconomyGameTests`, `docs/PORTING_PLAN.md`

- [ ] **Step 1: Write the exit GameTest** (`IMPORT` environment) `exit_legacy_world_economy`: install the Task 4/7
  fixtures into `<world>/customnpcs/` and the Task 10 player file into `playerdata/`, replace the server transport and
  bank registries with fresh ones, `LegacyWorldImport.run(server)`, log in the fixture player (survival, tagged), give
  them 2 oak logs: `/noppes transport travel @a[tag=<tag>] GtPort` (9001, type 1, cost 5 coins and 2 oak logs)
  succeeds, coins 115, the logs taken; bank 9001 public contents show 3 oak logs; the
  imported mail is listed; a quest with `RewardMoney` 10 and a valid `QuestMail` turned in → coins 125 and a second
  mail. `finally`: restore the registries, delete the files. Likely a guard over Tasks 4-11: mutation (do not upgrade
  `CostInv`) must fail it; ledger.
- [ ] **Step 2:** run; if it passes at once, do the mutation. **Step 3:** `$L/check.sh` green.
- [ ] **Step 4: `docs/PORTING_PLAN.md`:** a **2d-4 ✅** paragraph (ported parts, the approved rulings, item paths
  confirmed, fixed 1.12.2 bugs, review fixes, deferred minors, test counts); tick 2d-4 in "Next slices" and item 8 of
  stage 2; add to "Manual runClient checks still owed": the `/moneynpc` replies show translated with colours and the
  `€`/`₱` symbols; transporter chat lines translate; a 1.12.2 world's `customnpcs/` copied in shows its locations,
  banks, balances and mail through the commands; cross-dimension travel if Task 5 moved it here.
- [ ] **Step 5:** `$L/check.sh` green. **Step 6: Commit** "Finish stage 2d-4: exit test and porting plan".

### End of slice

- GameTests run 3 times, green each time (known flakes re-run once and noted). **If a fix wave lands after those
  runs, run the 3 gate runs again.**
- One fresh Opus reviewer reads the slice diff with the spec, this plan's Review Focus and the ledger rulings; one fix
  wave for Critical/Important findings, each RED → GREEN.
- Final report: rulings made (with cost if wrong), deferred minors, JUnit and GameTest counts, nothing pushed.

**Executor setup:** ledger at `.superpowers/sdd/2026-12-12-stage-2d4-transport-bank-mail/progress.md`; copy `check.sh`
from `.superpowers/sdd/2026-12-11-stage-2d3-dialogs-quests/` and change its `L=` line to
`L=.superpowers/sdd/2026-12-12-stage-2d4-transport-bank-mail`; `$L` above is that directory. Copy and update
`global-constraints.md`, `implementer-rules.md` and `reviewer-rules.md` from the 2d-3 ledger (add the lessons in
Global Constraints above). Execution is subagent-driven with no check-ins between tasks, 3 full gate runs at the end
(again after a late fix wave), one final Opus review, one fix wave, then the final report.
