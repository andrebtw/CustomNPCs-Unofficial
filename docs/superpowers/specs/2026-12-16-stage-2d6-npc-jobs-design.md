# Stage 2d-6: NPC Jobs Without Screens — Design

Date: 2026-12-16. Written from the porting plan (`docs/PORTING_PLAN.md`, "Next slices": roles and jobs come next; the
2d-5 paragraph with its deferred minors and follow-ups; the two open 2d-4 mail bugs) and the 1.12.2 sources. The user
asked for the design without a question round, so every choice below that the porting plan or the user does not state
is **the writer's call**, marked *(call)*, and open to the user's review.

1.12.2 sources (read-only): `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`
- `roles/{JobInterface,JobGuard,JobHealer,JobFarmer,JobFollower,JobChunkLoader,JobConversation,JobItemGiver,
  JobSpawner,JobBard,JobPuppet,JobBuilder}.java`, `roles/data/{HealerSettings,NPCSpawnerSetting,JobSpawnerCloneData,
  JobSpawnerNbtData}.java`, `api/constants/JobType.java`
- `entity/EntityNPCInterface.java` (`job` field; `addRegularEntries` adds `EntityAIJob` unless `AIDisabled`;
  `readEntityFromNBT`/`writeEntityToNBT` call `job.load/save` on the NPC root compound; `onDeath` →
  `job.aiDeathExecute`; `reset` → `job.reset`; `setDead`/killed → `job.killed`; `getOwner` returns the follower job's
  NPC; `followRange` 4 while it follows; `say(player, Line)`; `givePlayerItem`), `entity/data/DataAdvanced.java`
  (`NpcJob` key, `setJob` resets the job on the server), `entity/data/DataAI.java:433` (a plucking farmer does not walk
  home)
- `ai/EntityAIJob.java`, `ai/movement/EntityAIFollow.java`, `ai/selector/NPCAttackSelector.java:53` (guard targets)
- `controllers/ChunkController.java` (Forge chunk tickets), `controllers/GlobalDataController.java` (`global.dat`,
  `itemGiverId`), `controllers/data/PlayerItemGiverData.java` and `PlayerData` (`ItemGiverChained`, `ItemGiversList`)
- `client/Client.java:305` (`packetChatBubble`: the chat line `<npc name>: <text>` when `showMessage`),
  `shared/client/gui/util/NoppesStringUtils.formatText` (`{player}`, `@p`, `@npc`, `&` colour codes)

## Intent

A server admin gives NPCs jobs: a **guard** that attacks the mob types it is told to, a **healer** that buffs friends
and debuffs enemies nearby, a **farmer** that harvests ripe crops and stores them in a chest, a **follower** that walks
behind another NPC, a **chunk loader** that keeps its area loaded while players were recently near, a **conversation**
in which several NPCs speak lines to nearby players (and may start a quest), an **item giver** that hands items to
players who come close, and a **spawner** that calls helpers when it is attacked or killed. All of that runs on the
server and is ported here. The **bard** plays music only on the client (1.12.2 `MusicController`), so its settings are
kept but it plays nothing until stage 4 *(call)*. The **puppet** (client animation) and the **builder** (needs the
builder item, schematics and its screen) keep their data and do nothing *(call)*. Roles (trader, follower role,
companion, transporter, banker, postman, auctioneer) wait for 2d-7.

Until the stage 4 job editors exist, a job is set with vanilla `/data merge entity <npc> {NpcJob:<id>, ...}` on the
1.12.2 keys, exactly as 2d-5 set block settings *(call: no new commands)*, and 1.12.2 clones carrying a job keep it.

The slice also closes the two open 2d-4 mail bugs: outbox mail delivered twice (or lost) when the server crashes
between a delivery and the next save, and outbox entries that never expire.

## What can be tested without the GUI

Everything below is server behaviour covered by JUnit or GameTests that spawn NPCs, set their data with `/data merge`
or `load`, move mock players and other mobs, wait for ticks, and run commands:
- **Job data:** every job's 1.12.2 keys (and their old forms) load from an NPC compound and save back; unknown and
  unported job keys (bard, puppet, builder) survive a save; `NpcJob` switches the job and resets it; a 1.12.2 clone with
  a job spawns with it, its item stacks and stored entities upgraded.
- **Guard:** an NPC with `GuardTargets` attacks a zombie (1.12.2 form `entity.Zombie.name` and the 1.21 id), never a
  player or another NPC through the guard list, and ignores types not listed; the old `GuardAttackMobs`/`Animals`/
  `Creepers` flags become entries.
- **Healer:** an effect is applied to a friendly player in range every `Speed` ticks (type 0), to an enemy only for
  type 1, to everyone for type 2; one random target unless massive; not on itself unless `OnHimself`; not on mobs
  when `PossibleOnMobs` is off; the old `HealerRange`/`BeaconEffects` form loads.
- **Farmer:** a ripe wheat crop near the NPC is harvested (replanted at age 0), the item goes into a chest in range
  (`JobChestMode` 1), is dropped (2) or discarded (0); an unripe crop is left; melon and pumpkin beside an attached stem
  are taken; the NPC does not walk home while harvesting.
- **Follower:** an NPC whose `FollowingEntityName` names another NPC in range walks to it and stays within 4 blocks;
  a missing or killed leader stops it.
- **Chunk loader:** the 3×3 chunks around the NPC are force-loaded once a player was within 48 blocks, released
  10 minutes after the last one, on job change, on death and on removal; tickets survive a restart only for
  chunk-loader NPCs.
- **Conversation:** the lines are said in slot order by the named NPCs to available players in range, with their delays;
  a missing speaker or a fight stops it; `ConversationMode` waits for a player; the quest starts for available players
  when the last line is said.
- **Item giver:** a player within 3 blocks who meets the availability gets items by each giving method and each
  cooldown type, a line from `igLines`, nothing when the inventory has too few free slots; the per-player record
  survives a re-login and is imported from 1.12.2 player files; ids come from a world counter imported from
  `global.dat`.
- **Spawner:** an attacked spawner spawns its alive-set entries (clone or entity data) near itself with the attacker as
  their target, by spawn type, within the cooldown; a killed spawner spawns its dead set; spawned entities are
  despawned when they lose their target, wander out of range, or the spawner resets; peaceful skips monsters.
- **Mail:** outbox mail is delivered exactly once across a crash at every point between delivery and the next save;
  outbox mail older than the expiry is dropped and logged.

Not testable until stages 3/4: every job editor; the bard's music; the puppet's poses; the builder; the chat bubble
above a speaking NPC (the chat line is sent now); the farmer's held item seen by players; line sounds as heard.
These go to the manual runClient list.

## Goals

1. **Job framework** *(call: one `NpcJob` data holder on the NPC, the jobs as classes, as 1.12.2)*:
   - `noppes.npcs.roles.JobType` with the 1.12.2 ids (0 none, 1 bard, 2 healer, 3 guard, 4 item giver, 5 follower,
     6 spawner, 7 conversation, 8 chunk loader, 9 puppet, 10 builder, 11 farmer) and `noppes.npcs.roles.JobInterface`
     with the 1.12.2 hooks (`aiShouldExecute`, `aiContinueExecute`, `aiStartExecuting`, `aiUpdateTask`, `stop`,
     `reset`, `killed`, `aiDeathExecute(Entity)`, `delete`, `load`/`save`, `goalFlags`).
   - `NpcJob` (int, on the NPC root as 1.12.2 `DataAdvanced`) selects the job; the job's keys live **on the NPC root**
     (1.12.2 `job.save(compound)`). Changing `NpcJob` (`/data merge`, clone) replaces the job, resets it on the server
     and rebuilds the goals; the old job's keys are dropped at the next save (1.12.2) *(call)*.
   - **Lossless:** each ported job reads and writes its own 1.12.2 keys; the bard, puppet and builder keep their 1.12.2
     keys verbatim (`Bard*`, `Puppet*` and the root `Puppet` compound, `BuildX/Y/Z`, `Placing`) so they survive until
     their stage *(call)*. The 1.12.2 root key `Type` (written by both role and job, a 1.12.2 clash) is neither read
     nor written: `NpcJob` is the only selector *(call)*.
   - `NpcJobGoal` (1.12.2 `EntityAIJob`) runs the job's hooks; added by `rebuildGoals` unless `AIDisabled` or killed,
     with no flags except the farmer's `MOVE` (1.12.2 `AiMutex.PATHING`).
   - Hooks wired as 1.12.2: `reset()` → `job.reset()`; entering the killed state → `job.killed()` (not with
     `AIDisabled`); `die()` → `job.aiDeathExecute(killer)`; `remove()` → `job.delete()`.
2. **NPC lines** (1.12.2 `say(player, Line)`) *(call: a chat line now, the bubble in stage 4)*: `NpcLines.say(npc,
   player, text, sound)` sends `<npc name>: <text>` as a system message when the NPC can see the player and the text
   is not blank, after `{player}` and `@p` become the player's name, `@npc` the NPC's name and `&` the section sign
   (1.12.2 `formatText`); a non-empty sound id is played to that player only at the NPC (unknown ids skipped, logged
   once). The NPC's own interact lines (`DataAdvanced` lines) are not ported: where 1.12.2 fell back to them (item
   giver refusal) nothing is said *(call: lines come with their editor)*.
3. **Guard** (`JobGuard`): `GuardTargets` (list of strings) is kept as written; an entity matches an entry
   `entity.<Name>.name` through the 1.12.2 entity name table (`Zombie` → `minecraft:zombie`, the 1.12.2
   `EntityList` names, the same table the DataFixer uses) or an entry that is an entity type id *(call: new entries
   in the 1.21 form are accepted, old ones keep working)*. Players and CustomNPCs NPCs never match. A match makes
   `NpcAttackSelector` accept the entity before the faction check (1.12.2 order); range, sight and near-home rules
   still apply. The old flags `GuardAttackAnimals`, `GuardAttackMobs` (without creepers) and `GuardAttackCreepers` add
   the matching types at load *(fixed 1.12.2 bug: its `isAssignableFrom` test was reversed and added nothing; the port
   uses the entity type's `MobCategory`: `CREATURE` for animals, `MONSTER` without creepers for mobs)*.
4. **Healer** (`JobHealer`): `HealerData[{PotionID, Distance, Speed, Time, Amplifier, Type, OnHimself,
   PossibleOnMobs, IsMassive}]`, `PotionID` the 1.12.2 vanilla potion id (1 speed ... 27 unluck, a fixed table;
   unknown ids skipped and kept) *(call: no new key for newer effects)*; old form `HealerRange`, `HealerSpeed` (at
   least 10), `HealerType`, `BeaconEffects[{Slot→id, Integer→amplifier}]`. For each effect, every `Speed` ticks
   *(call: once per period; 1.12.2 fired on up to three consecutive ticks, which only refreshed the same effect)*: the
   living entities in the NPC box grown by `Distance` (half vertically), without the NPC unless `OnHimself`; an entity
   is an enemy when a player the faction is aggressive to, an NPC the faction is aggressive to, or a `Monster`; type 0
   gives to non-enemies, 1 to enemies, 2 to all; not massive: one random qualifying entity that does not already have
   the effect; massive: all qualifying, skipping animals and monsters unless `PossibleOnMobs`. Effect
   `Time` ticks at `Amplifier`; the NPC swings (main hand, else off hand) and looks at a single target.
5. **Farmer** (`JobFarmer`): keys `JobChestMode` (0 discard, 1 chest, 2 drop; default 1), `JobHolding` (an item
   stack, 1.12.2 form upgraded), `Range` (2..32, default 16). Every 1200 ticks (first scan 100 ticks after load, 1.12.2
   `blockTicks` 1100) the blocks within `Range` are scanned *(call: synchronously; 1.12.2 queued an async
   `MassBlockController` scan)*: crops and attached stems are tracked, and the nearest chest is remembered *(fixed
   1.12.2 bug: its "nearer chest" test never set a first chest, so mode 1 always dropped)*. Every 100 ticks the first
   tracked block that is ripe (a `CropBlock` at max age, or an attached stem) is the target: the NPC walks to it
   (teleports beside it after 400 ticks), swings, and harvests: a crop is set to age 0 and the NPC holds the crop item
   (the crop's loot drops, the first stack that is not the seed item, else the seed) *(call: 1.21 has no
   `getCrop`)*; a stem's fruit block is removed and held. Holding: mode 0 discards, mode 2 drops it at the NPC, mode 1
   walks to the chest and merges it in (drops what does not fit, or all of it when the chest is gone). While
   harvesting or carrying, the NPC does not walk home *(call: a transient flag the return goal reads; 1.12.2 wrote
   `ReturnToStart` and so changed the saved setting)*, and shows the held item in its main hand (vanilla slot only,
   `Weapons` untouched) *(call)*.
6. **Follower job** (`JobFollower`): `FollowingEntityName`. Every 10 ticks while not attacking, without a leader:
   the first living, not killed NPC (other than itself) within range whose name equals the key ignoring case becomes the
   leader; range is the NPC's aggro range clamped to 2..`NpcNavRange` (32). With a leader, `getOwner()` returns it, so
   `isFollower()` is true and the existing owner seams apply (near-home targeting, the return goal stands down), and
   the new `NpcFollowGoal` (1.12.2 `EntityAIFollow`, reused by the 2d-7 follower and companion roles) walks to it
   when farther than `followRange` 4 (speed 1 + distance/150, at most 3, +0.5 when it sprints), and teleports next to
   it when there is no path and it is more than 16 blocks away. The leader is dropped when it is removed, killed or
   farther than `NpcNavRange` *(call: 1.12.2 dropped and re-found it each time it came within range, the same result
   with extra searches)*; `stop()` drops it.
7. **Chunk loader** (`JobChunkLoader`): `ChunkPlayerLastSeen` (wall-clock millis, -1 never). Every 20 ticks: a player
   within 48 blocks sets it to now; once seen, while now is less than 10 minutes after it, the 3×3 chunks around the NPC
   are force-loaded (ticking) through a NeoForge `TicketController` (`customnpcs:chunk_loader`) with the NPC as the
   entity owner, chunks left behind released; after 10 minutes all are released. Released too on job change, death
   (killed state), removal and `reset`. At world load the controller's validation keeps entity tickets, and the
   NPC re-claims them on its first tick; tickets whose owner has not ticked as a chunk loader within 600 ticks of
   server start are released *(call: 1.12.2 re-forced every chunk-loader ticket at load; this keeps that and drops
   tickets of NPCs that no longer exist)*. A loaded or imported `ChunkPlayerLastSeen` later than now is read as now
   *(call)*.
8. **Conversation** (`JobConversation`): keys `ConversationLines[{Slot, Line, Npc, Sound, Delay}]`,
   `ConversationDelay` (400), `ConversationRange` (20), `ConversationMode` (boolean, old int form), `ConversationQuest`
   (-1), `ConversationAvailability` (a 2d-5 `Availability` compound), `ConversationQuestTitle` written as 1.12.2. The
   1.12.2 cycle: after the general delay, when every speaker name (lower-cased) is an NPC within 10 blocks that is not
   killed or attacking (rechecked every 20 ticks otherwise), and in mode on only when a player is within range (checked
   every 10 ticks), the first non-empty line is said, then each next one after its `Delay`; each line is said by the
   named NPC to every player in range who meets the availability (through goal 2); a speaker killed or attacking stops
   the conversation; after the last line the quest starts for every player in range who meets the availability and can
   accept it (`PlayerQuests.start`, not forced). The conversation restarts after `ConversationDelay`. A missing quest id
   is ignored.
9. **Item giver** (`JobItemGiver`): keys `ItemGiverId`, `igCooldownType` (0 timer seconds, 1 once, 2 daily),
   `igGivingMethod` (0 random, 1 all, 2 those the player lacks, 3 all if the player owns none, 4 chained), `igCooldown`
   (10), `igLines` (list of `{Line}`), `igJobInventory` (9 slots, 1.12.2 `NpcMiscInventory` form, items upgraded),
   `igAvailability`. Every 10 ticks while not attacking: players within 3 blocks who were not within 10 blocks at the
   previous check, who the NPC can see and who meet the availability, are offered the items: the cooldown is checked
   in the player's record (timer: `cooldown` seconds of wall clock since the last gift; once; daily: a later world day,
   `gameTime / 24000`), the items chosen by the method (chained: the slot at the player's index, which then advances
   modulo 9 *(fixed 1.12.2 bug: index 0 was skipped, so a chained giver never gave)*), and given only when the player
   has as many free main-inventory slots as stacks; each stack goes to the inventory (rest dropped at the player); one
   random `igLines` line is said; the record is set **after** the items are given. Nothing given → nothing said
   (goal 2). The id: `0` gets the next id from a new overworld `SavedData` `customnpcs_global` (`itemGiverId`, the
   1.12.2 `global.dat` key) when the NPC first ticks on the server *(call: 1.12.2 did it at load)*; clones already reset
   it to 0 (`cleanTags`, 2d-2).
   - Player record: a new attachment `item_giver_data` with the 1.12.2 keys `ItemGiverChained[{Slot→id,
     Integer→index}]` and `ItemGiversList[{Slot→id, Long→time}]` (`copyOnDeath`).
   - **Import:** `LegacyPlayerImport` gains the section `itemgivers` (not a second importer): the 1.12.2 lists are
     read from the player file; every imported time counts from the import *(lesson)*: each entry gets the import
     millis and is marked imported; a timer giver reads it as millis; a daily giver reading a marked entry turns it into
     the current day and clears the mark *(call: 1.12.2 stored both kinds in one long)*. `LegacyWorldImport` reads
     `global.dat` and raises the counter to its `itemGiverId` *(call: a world import of one key)*.
10. **Spawner** (`JobSpawner`): keys `SpawnerId` (8 random letters and digits when absent), `SettingWhenAlive` and
    `SettingWhenDead` (each `{SpawnType 0 one-by-one|1 all|2 random, Offset int[3], DespawnOnTargetLost,
    DataEntitys[{tab, name} | <entity compound>], SpawnMaximum}` with up to 7 entries), `SettingDistance` (60),
    `SpawnerCooldownSetting` (millis, 3000), `IsExactOffsetSpawn`, `DespawnInReset` (true); the old forms
    (`SpawnerWhenAlive/Dead`, `OffsetWhenAlive/Dead`, `DataEntitysWhenAlive/Dead`, `DespawnOnTargetLostWhenAlive/Dead`,
    and the oldest `SpawnerDoesntDie` + `SpawnerNBT1..6` + `SpawnerType` + `SpawnerX/Y/ZOffset`) load. Behaviour, 1.12.2:
    the target is the NPC's attack target, else its revenge target within `SettingDistance`, else one of its spawned
    entities' targets. Alive set: with a target within aggro range and off cooldown (millis, ×0.9..1.1 jitter), spawn by
    type (one-by-one cycles through the entries *(fixed 1.12.2 off-by-one: it ran one past the last entry and skipped a
    turn)*, all spawns every entry, random one); each entry spawns `count` (1..7) entities. Dead set: spawned at death
    (`aiDeathExecute`) with the killer as target. Position: the NPC position plus the offset (randomised, sign and
    scale, unless exact; `all` adds 2 unless exact), corrected to the end of a path the NPC can find there, else the
    NPC position. Peaceful difficulty skips `Monster` entities. Each spawned entity carries in its persistent data
    `NpcSpawnerId`, `NpcSpawnerSlot`, `NpcSpawnerDead` and the spawner's UUID `NpcSpawnerOwner` *(call: 1.12.2 stored
    the session entity id `NpcSpawnerEntityId`, meaningless after a reload)*, is given the target, and a spawned NPC
    gets `SpawnCycle` 4, `RespawnTime` 0, `ReturnToStart` false, `OnAttack` 0 (1.12.2). Spawned entities are checked
    every update: removed when dead, not ours, of the other set while `DespawnInReset`, or (with
    `DespawnOnTargetLost`) without a target; pulled back to the spawner when beyond `SettingDistance`. `reset`/`stop`
    adopt the spawner's living entities found within `SettingDistance` *(fixed 1.12.2 bug: it adopted only dead ones)*
    and check them; `killed` resets. A clone entry spawns through `CloneStore` (legacy clones upgraded, 2d-2); an
    entity entry through the 2d-5 `LegacyEntityData` path (a 1.12.2 compound marked `DataVersion` 1343 by the clone
    upgrade). Spawned entities are never stored in the NPC save (1.12.2).
11. **Bard, puppet, builder** keep their keys (goal 1) and do nothing *(call)*: the bard's music, the puppet's poses
    and the builder are stages 4 (bard, puppet) and 4/5 (builder: the builder item, schematics and its screen).
12. **Legacy NPC data:** `LegacyCloneUpgrader` (used by clones, soulstones, the cloner and spawner entries) upgrades
    the job keys that hold items or entities: `igJobInventory` items and `JobHolding` through `LegacyItems`, spawner
    entity entries marked with `DataVersion` 1343 for a later upgrade at spawn (as 2d-5 soulstones); nothing else in the
    job keys changes. The 2d-2 note "jobs stay in the file, unlogged" becomes "jobs are read".
13. **Mail outbox, exactly once** (2d-4 final-review minor): each outbox mail gets an `OutboxId` (a random UUID string
    in the mail compound, assigned when added; imported and older outbox entries get one at load). Delivery (login and
    the 200-tick check) copies into the mailbox only the mails whose id is not in the player's new
    `OutboxReceived[{Id, Time}]` list (in the mail attachment), adds each id there, and **keeps the outbox entry**. When
    the player's file is written (`PlayerEvent.SaveToFile`, fired after the file is replaced), the outbox drops that
    player's entries whose ids are in the list. Received ids older than the outbox expiry are pruned. So: player file
    saved, outbox not → the ids skip the entries; outbox saved, player file not → impossible (the outbox drops entries
    only after the file); neither → delivered again once, since the first delivery was lost with the player file
    *(call)*.
14. **Mail outbox expiry** (2d-4 follow-up): an outbox entry whose send time (`TimeWhenReceived`) is more than
    `OUTBOX_EXPIRE_DAYS` (90) days ago is dropped at the 200-tick check or server start, with one log line naming the
    player UUID, sender, money and item count *(call: 90 days, a constant until the config slice; mail in a mailbox
    still expires 30 days after arrival, 2d-4 F1)*.
15. **Constants** *(call, as 2d-5 ruling 14)*: `NpcNavRange` 32 (2d-5), chunk loader 48 blocks and 10 minutes, item
    giver 3 and 10 blocks, outbox expiry 90 days, until a config slice.
16. **Exit test:** one arena story: a guard NPC kills a zombie; a healer gives a survival player regeneration; a
    conversation between two NPCs ends by starting a quest for the player; an item giver gives the player its items
    once (`once`) and refuses the second time; a spawner attacked by the player spawns its clone helper targeting the
    player; a farmer harvests a ripe wheat into a chest; the follower job walks to its leader; a 1.12.2 clone of an item
    giver with a 1.12.2 item in `igJobInventory` spawns with the job and gives the upgraded item.

## Fixed 1.12.2 bugs

- The guard's old `GuardAttackAnimals/Mobs/Creepers` flags added nothing (reversed `isAssignableFrom`).
- The farmer never found a first chest (the nearer-chest comparison only replaced an existing one), so chest mode
  always dropped; it also overwrote the saved `ReturnToStart` while harvesting.
- A chained item giver never gave anything (index 0 skipped and never advanced).
- The spawner's one-by-one type ran one past the last entry; `reset` adopted only dead spawned entities, so a reload
  orphaned every living helper; it tracked helpers by session entity id.
- `HealerSettings.setTime` set the speed (API only; noted, the port has no API yet).
- The root key `Type` was written by both the role and the job; the port reads neither (goal 1).

## Non-goals (this slice)

- Every job editor screen and packet (stage 3/4); the chat bubble (stage 4).
- The bard's music, the puppet's poses, the builder's building (goal 11).
- Roles (2d-7): trader, follower role, companion (and its guard job), transporter, banker, postman, auctioneer; the
  owner targeting goals (`OwnerHurtByTarget`, `OwnerHurtTarget`) come with them.
- NPC interact, killed and world lines (`DataAdvanced` lines), scripted job events, the `IJob*` script API (stage 5).
- New commands: jobs are set with `/data merge entity` on the 1.12.2 keys *(call, as 2d-5 ruling 12)*.
- Border regions, the config slice, crafting recipes (2d-5 follow-ups).
- 2d-5 deferred minors, except: **taken** (T9) the kept-stack notes "dropped"/"removed" wording in `LegacyItems`
  (this slice adds callers) *(call)*. The border TNT question (R12) is put to the user as a ruling.

## Anti-goals (failure even if it "works")

- **Items or entities duplicated:** an item giver paying twice in one tick or across a re-login, a spawner spawning past
  its cooldown or a clone helper twice per turn, a farmer duplicating a harvest, outbox mail delivered twice.
- **Items lost:** an item giver taking its cooldown when the gift failed; a farmer dropping into the void; outbox mail
  lost by the crash fix.
- **A guard or healer acting on the wrong side:** a guard attacking players or NPCs through its list; a healer
  poisoning friends with a type 0 effect.
- **A chunk ticket that outlives its NPC** (the world keeps a chunk loaded forever).
- **A follower stuck teleporting** in a loop or into a wall.
- **A saved setting changed by behaviour** (1.12.2 farmer `ReturnToStart`); a 1.12.2 file changed by loading it.
- **Server-thread blocking:** a synchronous farmer scan larger than its range, network name lookups.

## Constraints

- NeoForge 21.11.48, Minecraft 1.21.11, Java 21; every API checked in the 21.11.48 sources jar, never from memory (in
  particular `TicketController`/`RegisterTicketControllersEvent`/`LoadingValidationCallback`, `PlayerEvent.SaveToFile`,
  `IEntityExtension.getPersistentData`, `CropBlock.isMaxAge`/`getStateForAge`, `AttachedStemBlock.FACING`,
  `ChestBlockEntity`/`Container`, `MobCategory`, `PathNavigation.createPath`, `ServerPlayer.connection.send` of a
  sound packet, `EntityType.byString`).
- Code may be copied only from the 1.12.2 repo (CC BY-NC 3.0) and the NeoForge MDK.
- NPC keys: the 1.12.2 keys only. New stored names: the `customnpcs_global` SavedData, the `item_giver_data`
  attachment, the spawned entities' `NpcSpawnerOwner`, the mail `OutboxId` and `OutboxReceived`, the import section
  `itemgivers`, the ticket controller id.
- Reuse: `Availability` (2d-5), `PlayerQuests.start/canAccept`, `FactionChecks`, `CloneStore`, `LegacyCloneUpgrader`,
  `LegacyEntityData`, `LegacyItems`, `CostItems`-style main-inventory counting, `LegacyPlayerImport` +
  `LegacyImportRecord` (a section, never a second importer), `LegacyWorldImport`, the `NpcAttachments` and `SavedData`
  patterns, the GameTest helpers of `NpcStoryGameTests`, `NpcEconomyGameTests`, `NpcCommandGameTests`,
  `NpcBlockGameTests`, `NpcItemGameTests`, `NpcCombatGameTests.ARENA`.
- GameTests follow the 2d-3..2d-5 rules (see the plan's Global Constraints).

## Left to the builder

- Package layout (`noppes.npcs.roles` for jobs as 1.12.2, `noppes.npcs.roles.data` for their data, `ai.NpcJobGoal`,
  `ai.movement.NpcFollowGoal`, `util.NpcLines`, `world.GlobalData` suggested).
- The 1.12.2 entity name table for guard entries (copy the names from the 1.12.2 `EntityList` registrations or the
  DataFixer's entity rename map; record which in the report).
- How the farmer reads crop drops (loot table context) and finds attached stems in 1.21.
- How a GameTest observes forced chunks (`ServerLevel.getForcedChunks` or the ticket manager).

## Success criteria

- `/data merge entity <npc> {NpcJob:3, GuardTargets:["entity.Zombie.name"]}` makes an NPC kill zombies; the other
  seven jobs work the same way from their 1.12.2 keys.
- A 1.12.2 clone with any job spawns with it; bard, puppet and builder keys survive a save.
- Outbox mail arrives exactly once across crashes and expires after 90 days.
- The full suite stays green; the porting plan gains a 2d-6 paragraph and its manual runClient checks; the README
  progress table and card are updated.
