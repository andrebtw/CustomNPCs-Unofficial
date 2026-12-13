# Stage 2d-5: Items and Blocks Without Screens — Design

Date: 2026-12-13. Written from the porting plan (`docs/PORTING_PLAN.md`, stage 2 item 5 "Items: NPC wand, mob cloner,
scripter, mounter, teleporter. Data components for their state", item 6 "Blocks: the simple ones first (border,
waypoint, redstone, mailbox, carpentry bench)", and the "Next slices" note: items and blocks that only open a GUI move to
stages 3/4; the pather's block click, the soulstones and the mounter may join a 2d slice) and the 1.12.2 sources. The
user asked for the design without a question round, so every choice below that the porting plan or the user does not
state is **the writer's call**, marked *(call)*, and open to the user's review.

1.12.2 sources (read-only): `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`
- `items/{ItemNpcCloner,ItemNpcScripter,ItemMounter,ItemTeleporter,ItemSoulstoneEmpty,ItemSoulstoneFilled,
  ItemNpcMovingPath}.java`; `ServerEventsHandler.cnpcEntityInteract` (soulstone store, tool clicks on entities);
  `entity/EntityNPCInterface.processInteract` (tool clicks on NPCs, pather registration);
  `ScriptPlayerEventHandler` (lines 340-410: the teleporter never breaks blocks)
- `packets/server/SPacketToolMobSpawner.java` (cloner summon, `spawnClone`, `groundOffset`),
  `packets/server/SPacketToolMounter.java` (mounter, read for the non-goal)
- `blocks/{BlockWaypoint,BlockBorder,BlockNpcRedstone,BlockMailbox,BlockCarpentryBench,BlockInterface}.java`,
  `blocks/tiles/{TileWaypoint,TileBorder,TileRedstoneBlock,TileNpcEntity,TileMailbox}.java`
- `controllers/data/Availability.java` (+ `AvailabilityStackData`, `AvailabilityMoneyData`, `AvailabilityStoredData`,
  `AvailabilityScoreboardData`, `AvailabilityFactionData`), `constants/EnumAvailability*.java` (already copied in 2a)
- `CustomNpcs.java` (`SoulStoneAnimals`, `SoulStoneNPCs`, `NpcNavRange`, `OpsOnly`), `CustomNpcsPermissions.java`
- `controllers/data/RecipesDefault.java` (cloner and soulstone recipes, read for the non-goal)
- assets: `blockstates/`, `models/block/`, `textures/blocks/{border,border_side,waypoint,npcredstoneblock,
  npcredstoneactiveblock}.png`, `textures/items/npcsoulstone{empty,filled}.png`, `lang/en_us.lang`

## Intent

A server admin builds adventure areas with the CustomNPCs blocks and tools: a **waypoint** that completes "find this
place" quest objectives, a **border** that turns players back until they meet its conditions, a **redstone block**
that powers when a qualifying player comes near, **soulstones** that catch an animal (or NPC) and release it elsewhere,
the **pather** that sets an NPC's home or patrol points by clicking blocks, the **mob cloner** that summons a stored
clone, and the **teleporter** that jumps the holder to the block they look at. All of that runs on the server and is
ported here. Everything those blocks and tools do only through a screen (the waypoint, border and redstone editors,
the cloner's clone picker, the mounter's mount picker, the scripter's script editor, the mailbox, the carpentry
bench's recipes) comes with stages 3 and 4. Until then the block settings are set with vanilla `/data merge block`
on their 1.12.2 keys and tool state with `/give` components, and 1.12.2 data holding these items keeps them.

This slice finishes stage 2 items 5 and 6 as far as they go without screens, and closes the gap 2d-3 left: LOCATION
objectives could only be completed by command.

## What can be tested without the GUI

Everything below is server behaviour covered by JUnit or GameTests that place blocks, set their data, move mock
players, call `useOn`/`interact`/`swing` on items, or run commands:
- **Waypoint:** a player inside its range completes a matching LOCATION objective (step rules, once, chat line),
  the quest turns in when `Instant`; the range floor of 2; an unnamed waypoint does nothing.
- **Border:** a survival player who fails its availability is moved in front of it (climbing to a free 2-block space
  within its height) and told the message; a creative player passes unless `Bordercreative`; an ender pearl thrown
  into it by such a player is discarded; a player who meets the availability passes; a new border copies an adjacent
  border's settings.
- **Redstone block:** turns on (15 power, strong and weak) when a player meeting its availability enters the on-range,
  off when none is left in the off-range; detailed per-axis ranges; frozen NPCs (`/noppes config freezenpcs`) turn it
  off.
- **Availability:** every 1.12.2 condition family evaluated against a real player (day time, dialogs, quests,
  factions, scoreboard, money, items, player names, health, creative-only, level), the old key forms, and the
  conditions that depend on systems not ported yet.
- **Soulstones:** storing an animal (removed, filled stone given, empty stone used outside creative), refusing a
  player and (by default) an NPC, storing once when clicked twice, releasing at a block (a new UUID, full health,
  an NPC homed there), a 1.12.2 filled stone releasing an upgraded entity.
- **Pather:** right-clicking an NPC registers it in the item; a block click sets the home of a non-path NPC or appends
  a patrol point (no duplicate of the last point, a far-point warning); an NPC in another loaded dimension is found.
- **Mob cloner:** a sneaking use on a block with stored settings summons the server clone (by tab and name) or the
  embedded entity data, standing on the block; missing data keeps the settings and tells the player.
- **Teleporter:** a swing moves the holder onto the block they look at (up to 80 blocks), never into an entity's box;
  the teleporter never breaks blocks.
- **Legacy items:** a 1.12.2 filled soulstone, cloner, pather, mailbox (with its type) and the other new ids in an
  imported mail, bank cell, NPC inventory or quest reward survive the import with their state as components.
- **Tool clicks on NPCs:** the wand, cloner, mounter and scripter claim the click (no stop-and-look, the NPC drops its
  target), as 1.12.2.

Not testable until stages 3/4 (screens and packets): every editor these blocks and tools open; picking a clone into
the cloner; mounting with the mounter; the scripter; the teleporter's dimension list; the mailbox and carpentry bench
screens and their renderers; the pather's path preview; block and item models and textures (manual `runClient` list).

## Goals

1. **Registration** of the 1.12.2 ids *(call: keeping the 1.12.2 ids, as the 2d-2 `customnpcs:customnpcprojectile`
   ruling)*: items `npcmobcloner`, `npcscripter`, `npcmounter`, `npcteleporter`, `npcsoulstoneempty` (stacks of 64),
   `npcsoulstonefilled` (1), `npcmovingpath`; blocks with block items `npcwaypoint`, `npcborder`, `npcredstoneblock`,
   `npcmailbox`, `npccarpentybench` (the 1.12.2 spelling). All in the creative tab except the filled soulstone (1.12.2).
   Tools are stacks of 1. Block properties as 1.12.2: waypoint metal, strength 5/10; border stone, unbreakable,
   resistance 10; redstone block strength 50/2000; mailbox metal 5/10; carpentry bench wood 5/10. Breakable blocks
   drop themselves (loot tables). Tool items use a placeholder handheld model as the wand does *(call: the 1.12.2
   tools are OBJ models, stage 4)*; soulstones and blocks get their 1.12.2 textures with 1.21 model files. Tooltips use
   the 1.12.2 `info.item.*` keys. Lang names and every message key used below are copied from 1.12.2 `en_us.lang`.
2. **Mailbox and carpentry bench are placeable blocks with no behaviour yet** *(call)*: both rotate to face the placer
   (`rotation` 0..3); the mailbox keeps its three looks as a `type` property 0..2 and drops itself with that type.
   Their screens (`PlayerMailbox`, `PlayerAnvil`) and the mailbox renderer are stage 3/4. Registering them now keeps
   1.12.2 mailboxes and benches held in imported data (quest rewards, NPC inventories, mail, banks) instead of
   dropping them at import.
3. **Data components** for the item state *(call: one component per item, typed, 1.12.2 key names inside where they
   are kept)*, each persistent and synced to clients (tooltips):
   - `customnpcs:soulstone` on the filled stone: the stored entity's data, its `DataVersion`, the type's translation
     key (`Name`), an optional `DisplayName` and `ExtraText` (1.12.2 tag keys).
   - `customnpcs:cloner_settings` on the cloner: `Name`, `Tab`, `isServerClone`, an optional `EntityNBT` and its
     `DataVersion` (1.12.2 `Settings`).
   - `customnpcs:pather_target` on the pather: the NPC's UUID and level key *(call: 1.12.2 stored the session entity
     id, the UUID and an int dimension; the entity id means nothing after a restart)*.
4. **Legacy item upgrade:** `LegacyItems.fix` gains a post-fix step: after the DataFixer, a 1.12.2 tag left in
   `minecraft:custom_data` of these items becomes its component (filled soulstone `Entity`/`Name`/`DisplayName`/
   `ExtraText` with `DataVersion` 1343; cloner `Settings` with `EntityNBT` marked 1343; pather `NPCUUIDMost/Least` and
   `NPCDIM` -1/0/1, `NPCID` dropped); a mailbox's 1.12.2 damage (`Damage` 0..2, wherever the fixer leaves it) becomes
   its block-state `type`. Every import path already goes through `LegacyItems` (NPC inventories and drops, quest
   rewards and objectives, dialogs, transport costs, bank contents, mail), so no import gains a section and
   `LegacyPlayerImport` is untouched. The stored legacy **entity** data is upgraded when it is released or summoned,
   not at import *(call: the upgrade needs the level, and the stone stays as 1.12.2 wrote it until used)*: an NPC
   through `LegacyCloneUpgrader` (2d-2), any other entity through the DataFixer `ENTITY` reference from 1343.
5. **Availability** *(call: ported here because the border and the redstone block are useless without it; dialogs,
   dialog options and quest reward drops reuse it later)*: `Availability` over its compound, lossless (unknown keys
   survive), reading the 1.12.2 keys (`AvailabilityDayTime` int[2] or the old `EnumDayTime` int,
   `AvailabilityMinPlayerLevel`, `AvailabilityDialogs[{ID, Availability}]` and the old `AvailabilityDialog[2-4]Id`
   keys, `AvailabilityQuests` and the old `AvailabilityQuest[2-4]Id`, `AvailabilityFactions[{ID, Stance,
   Availability}]` and the old `AvailabilityFaction[2]Id`, `AvailabilityScoreboards` and the old
   `AvailabilityScoreboard[2]Objective`, `AvailabilityPlayerNames[{Name, Availability}]`, `AvailabilityStoredData`,
   `AvailabilityMoneys`, `AvailabilityHealth`/`AvailabilityHealthType`, `OnlyGM`, `NpcMiscInv` + `AvailabilityMiscInv`
   (9 item slots), `AvailabilityRegions` if present; at most 10 entries per list, 1.12.2 `max`), and
   `isAvailable(ServerPlayer)` with the 1.12.2 order and rules: no condition set → available; day time window by
   hours; dialog read/unread; quest `After|Before|Active|NotActive|Completed|CanStart` through `PlayerQuests`; faction
   stance `Is|IsNot` through the 2b `FactionChecks`; scoreboard `EQUAL|BIGGER|SMALLER` on the player's score; money
   and donations through `PlayerMoney`; items `Contains|Except` anywhere in the inventory through
   `PlayerQuests.compareItems`; player names `Only|Except`; health percentage above/below; creative only; minimum XP
   level. Two families depend on systems not ported: **regions** (1.12.2 `BorderController` zones) treat the player as
   outside every region *(call: no region exists yet; `InSide` fails, `OutSide` passes)*; **stored data** (script
   player data, stage 5) sees an empty store, so `ONLY` and number comparisons fail and `EXCEPT` passes, as 1.12.2 did
   for a player with no such key. Availability is not wired into dialogs or quest reward drops in this slice
   *(call: those paths belong to their screens and to a rewards follow-up)*.
6. **Waypoint block** (`TileWaypoint`): block entity keys `LocationName`, `LocationRange` (read as at least 2, default
   10). Every 10 ticks, when named, every player within the block box grown by the range on each axis is offered to
   the 2d-3 quest progress rules: for each active quest (missing quests skipped, `Step` 2 skips a complete quest,
   `Step` 1 stops at the first objective not done), each LOCATION objective whose target name **equals** the waypoint
   name (case-sensitive, 1.12.2) and is not found yet is marked found, the `quest.message.location.1` line is sent when
   the quest has `ShowProgressInChat` (1.12.2 gated it here), and the quest is checked for completion (so an `Instant`
   quest turns in). The 1.12.2 "recently checked" list never held anyone, so every player in range is checked each
   time; marking found is idempotent, so the result is the same *(call: not ported)*.
7. **Border block** (`TileBorder`): keys `BorderAvailability` (an availability compound), `BorderRotation`,
   `BorderHeight` (default 10), `BorderMessage` (default `availability.areaNotAvailable`, empty = no message),
   `Bordercreative`. Every tick, for each player and each player-thrown ender pearl in the column from the block up
   `height + 1` blocks: a creative player passes unless `Bordercreative`; a player who meets the availability passes;
   otherwise the player is moved to the centre of the block in front of the border (rotation 0 north, 1 east, 2 south,
   3 west, 1.12.2), starting at their own height and climbing until two air blocks or the height is reached, and the
   message is shown on the action bar; a pearl whose thrower was moved is discarded. The block's `rotation` 0..3
   property faces the placer (1.12.2 horizontal index) and is the rotation the block entity uses *(call: the state is
   the source; a `/data merge` of `BorderRotation` sets the state on the next tick)*. On placement, the settings of an
   adjacent border (the six faces first, then the 1.12.2 ring of 20 neighbours above, level with and below) are copied
   and `copy.settings.adjacent.block` is sent; the rotation stays the placer's.
8. **Redstone block** (`TileRedstoneBlock`): keys `BlockOnRange` (12), `BlockOffRange` (20), `BlockIsDetailed`,
   `BlockOnRangeX|Y|Z`, `BlockOffRangeX|Y|Z`, `BlockActivated`, and the availability keys **at the root** of the same
   compound (1.12.2 `availability.save(compound)`). Block state `active`; 15 strong and weak power while active, 0
   otherwise; neighbours of all six sides are updated on every change, placement and removal. Every 10 ticks (20 when
   the on-range exceeds 10): with frozen NPCs it turns off; off → on when a player meeting the availability is in the
   on-range box (block box grown by the range or the per-axis ranges); on → off when none is left in the off-range
   box.
9. **Soulstones** (`ItemSoulstoneEmpty.store`, `ItemSoulstoneFilled.Spawn`): right-clicking a living non-player entity
   with an empty stone, in the main hand: allowed for animals (`Animal`) when `SoulStoneAnimals` (true), for NPCs when
   `SoulStoneNPCs` (false) *(the companion and follower owner exceptions wait for roles)*; refused with
   `availability.permission` otherwise. Stored: the entity's full data without passengers *(call: 1.12.2 stored the
   riders too and left them in the world, duplicating them on release)*, NPC data cleaned with `CloneStore.cleanTags`;
   the type key `entity.<type>.name`-equivalent 1.21 description id; `DisplayName` for NPCs (their name) and named
   mobs. The filled stone goes to the inventory or is dropped at the player; one empty stone is used outside creative;
   the entity is removed. A removed or dead entity is never stored *(reentrancy)*. Using a filled stone on a block
   spawns the entity on top of it (centre, `y + 1.2`, 1.12.2), at full health; an NPC is homed on that spot; the
   entity gets a **new UUID** each release *(call: a creative player keeps the stone, and two entities must not share
   a UUID)*. The stone is used only after the spawn succeeded (outside creative); a failed spawn sends
   `error.failedToSpawn` and keeps it.
10. **Pather** (`ItemNpcMovingPath`): right-clicking an NPC (main hand) stores it in `pather_target` and sends
    `message.pather.register` (NPC name, stack name) when it changed, and the NPC drops its attack target. Using it on
    a block (main hand, gamemaster *(call, as the wand)*), with the stored NPC loaded in its level: an NPC whose
    `MovingType` is not 2 gets its start position set to the block (`message.pather.home`); a moving-path NPC gets the
    block appended to its path unless it equals the last point (`message.pather.added`), with
    `message.pather.warn.added` when it is more than `NpcNavRange` (32) blocks from the previous last point. The 1.12.2
    crash on an empty path (it read the last point before checking) is fixed: the first point needs no distance check.
    The sneak-click path editor waits for stage 4.
11. **Mob cloner** (`SPacketToolMobSpawner`, cloner branch): a **sneaking** use on a block (main hand, gamemaster)
    with `cloner_settings` summons on top of the block (`groundOffset`, the clicked block's position + 1, 1.12.2):
    `isServerClone` → the clone `Name` from tab `Tab` read through `CloneStore` (legacy clones upgraded as 2d-2);
    otherwise `EntityNBT` (upgraded when legacy). It spawns through the 2d-2 clone path (`CmdClone.spawnClone` for NPCs,
    the 2d-2 handling for other kinds). Nothing to spawn → `Failed to create an entity out of your clone` (1.12.2
    literal) and the settings are **kept** *(call: 1.12.2 deleted them, losing an embedded clone on a missing file)*.
    A summon that succeeds with no `Name` stores the entity's name as `Name` (1.12.2). The non-sneaking use (clone
    picker), and the cloner on an entity (save as clone), are stage 4.
12. **Teleporter** (`ItemTeleporter.onEntitySwing`): a swing with it in hand (gamemaster) traces 80 blocks along the
    look, stopping at fluids; no hit → nothing; when the eye is inside another entity's box → nothing (1.12.2); a block
    hit → from that block, move up while not air, and teleport the player to its centre, `y + 1`. The teleporter never
    breaks or attacks blocks (1.12.2 cancelled `LeftClickBlock`) *(call)*. The right-click dimension list waits for
    stage 4.
13. **Tool clicks on NPCs** (1.12.2 `processInteract`): the wand, cloner, mounter and scripter in the main hand claim
    a right-click on an NPC: the NPC drops its attack target, and it neither stops nor looks at the player *(call:
    1.12.2; the wand's own NPC click opens the editor in stage 4)*. The mounter and scripter have no other behaviour
    in this slice.
14. **Configuration constants** *(call, as 2d-4 ruling 11)*: `SoulStoneAnimals` true, `SoulStoneNPCs` false,
    `NpcNavRange` 32 (1.12.2 floor 16) until a config slice. 1.12.2 permission nodes become gamemaster for the tools
    (cloner, pather, teleporter; the wand already is) and **none for soulstones** *(call: 1.12.2 `SOULSTONE_ALL`
    defaulted to everyone, and soulstones are a survival item)*.
15. **Exit test:** a story in one arena: a 1.12.2 quest with a LOCATION objective (2d-3 fixture form) is started; a
    border whose availability needs that quest finished turns the survival player back; a waypoint named for the
    objective completes the `Instant` quest when the player walks in; the border then lets them pass; a redstone block
    with the same availability powers a lamp once they are near; a 1.12.2 filled soulstone holding a pig (fixture item,
    through `LegacyItems.fix`) releases a pig on a block.

## Fixed 1.12.2 bugs

- The pather crashed on an NPC with an empty path (`list.get(list.size() - 1)` before the empty check).
- A soulstone stored its entity's riders and left them in the world: releasing duplicated them.
- A failed cloner summon deleted the cloner's settings, losing an embedded clone.
- `Availability.load` read every player name's type from the root `Availability` key instead of the entry's, so
  every `Except` name loaded as `Only`; the old quest keys (`AvailabilityQuestId`...) were loaded into the dialog
  conditions; an out-of-range faction type changed the stance. All three read as intended *(call)*.
- A creative player's filled soulstone released entities with the same UUID each time (new UUID per release).

## Non-goals (this slice)

- Every screen, container and packet: the waypoint, border and redstone editors (opened by placing them or clicking
  with the wand), the cloner's clone picker and save-as-clone, the mounter's picker and its mounting
  (`SPacketToolMounter`), the scripter (stage 5 too), the teleporter's dimension list, the pather's path editor and
  preview, the mailbox screen and renderer, the carpentry bench screen and recipes.
- Crafting recipes (the 1.12.2 wand, cloner and soulstone recipes were carpentry "global" recipes of the
  `RecipeController`): the items come from the creative tab or `/give` until a recipes slice *(call)*.
- The companion and follower soulstone rules, `refuseSoulStone`, companion re-ownership on release (roles).
- The other 1.12.2 items and blocks (builder, placer, remover, replacer, saver, boundary, NBT book, scripted items,
  doors and blocks, copy block, the custom blocks): their ids stay unregistered and imported stacks of them are
  dropped and logged, as today.
- Wiring `Availability` into dialogs, dialog options and quest reward drops; the border regions (`BorderController`)
  and their commands; player stored data.
- New commands: block settings use `/data merge block` on the 1.12.2 keys and item state `/give` components
  *(call: no screen-free editor is worth a command set that stage 4 replaces)*.
- 2d-4 deferred minors outside these files: the outbox crash-window duplicate, outbox expiry and the rest stay for a
  mail follow-up *(call: nothing in this slice touches mail)*. Taken: the stale "Money, donat and mail rewards come
  with 2d-4" javadoc above `PlayerQuests.payMoney` (the waypoint task edits `PlayerQuests`/`QuestEvents`).

## Anti-goals (failure even if it "works")

- **An entity duplicated or lost by a soulstone**: stored twice, released with its riders, a stone used up by a
  failed release, an entity removed without a stone given.
- **A quest objective completed by the wrong waypoint** (another name, a quest step not reached) or its chat line sent
  twice.
- **A player trapped or pushed through a wall by a border**: the move goes to the block in front, climbing to air, as
  1.12.2; creative players without `Bordercreative` are never moved.
- **An item lost at import** because its id is unregistered or its 1.12.2 tag does not convert: the new ids load, the
  tags become components, and a tag that does not convert stays in `custom_data` (logged), never dropping the stack.
- **A redstone block that stays powered** after the last qualifying player left, or powers while NPCs are frozen.
- **Changing a 1.12.2 file** by loading or importing it.

## Constraints

- NeoForge 21.11.48, Minecraft 1.21.11, Java 21; every API checked in the 21.11.48 sources jar, never from memory
  (in particular `DataComponentType.Builder.persistent/networkSynchronized`, `BlockEntityType` and
  `BaseEntityBlock`/`EntityBlock.getTicker`, `BlockEntity.loadAdditional/saveAdditional(ValueInput/ValueOutput)`,
  `Block.getSignal/getDirectSignal/isSignalSource`, `IItemExtension.onEntitySwing`, the `ThrownEnderpearl` owner,
  `Entity.saveWithoutId` and passengers, `ServerLevel.getEntity(UUID)`, `Scoreboard` score lookup,
  `References.ENTITY`).
- Code may be copied only from the 1.12.2 repo (CC BY-NC 3.0) and the NeoForge MDK.
- No new NBT keys on the NPC. Block entities use the 1.12.2 keys; the only new stored names are the three component
  ids and their `DataVersion` fields.
- Reuse: `LegacyItems` (one post-fix hook, no second fixer), `LegacyCloneUpgrader`, `CloneStore`, `CmdClone.spawnClone`
  and its ground helper, `NpcSpawner`, `PlayerQuests` (`progress`, `checkCompletion`, `compareItems`, `canAccept`),
  `QuestEvents.countProgress` (opened for the waypoint), `FactionChecks`, `PlayerMoney`, `PlayerDialogData`,
  `CustomNpcs.freezeNpcs`, the `NpcStoryGameTests`/`NpcEconomyGameTests`/`NpcCommandGameTests` helpers.
- GameTests follow the 2d-3/2d-4 rules (unique names, tags and positions, cleanup in `finally`, `contains`, own
  environment for server-wide state such as frozen NPCs).
- File I/O: none new.

## Left to the builder

- Package layout (`noppes.npcs.blocks`, `noppes.npcs.blocks.entity`, `noppes.npcs.items`, `noppes.npcs.availability`
  suggested) and whether the tick logic lives in the block entity or a helper.
- The 1.21 block and item model files (the 1.12.2 `customnpcs:block/orientable` parent and the redstone
  active/inactive models translated); the mailbox and bench placeholder models.
- Where the DataFixer leaves a 1.12.2 mod item's `Damage` and custom tag (confirm with a fixture, record in the
  report).
- The exact 1.21 equivalent of the 1.12.2 type name stored in `Name` (`EntityType.getDescriptionId()` expected).

## Success criteria

- A waypoint set with `/data merge block <pos> {LocationName:"Town"}` completes a "Town" LOCATION objective when a
  player walks near.
- A border with a quest condition turns a player back until they finish the quest; a redstone block lights a lamp when
  a qualifying player comes near.
- An animal caught in a soulstone is released elsewhere, once; a 1.12.2 filled soulstone in imported data releases its
  entity.
- The pather sets home and patrol points by clicking blocks; the cloner summons a stored clone; the teleporter jumps.
- The full suite stays green; the porting plan gains a 2d-5 paragraph and its manual runClient checks; the README
  progress table and card are updated.
