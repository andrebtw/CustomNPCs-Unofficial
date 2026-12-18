# CustomNPCs-Unofficial: 1.12.2 Forge → 1.21.11 NeoForge

Source: `../CustomNPCs-Unofficial` (read-only reference, 1,660 files / ~210k lines).
Target: this repo. NeoForge 21.11.x, ModDevGradle 2.0.x, Java 21, Parchment mappings.
License: CC BY-NC 3.0 (inherited from upstream). Only that repo is used as a source.
No decompiled jars, no CannibalVox code.

Decisions made up front:
- **Mod id `customnpcs`, base package `noppes.npcs`.** The 1.12.2 names are kept. User scripts
  call `noppes.npcs.api.*`, so keeping the package means scripts work after a type-level update.
- **Ported, not copied wholesale.** The old repo is used as a reference while each subsystem is
  rewritten against 1.21.11 types. Files are copied only when they are MC-free (bucket A).
- **Saves:** 1.12.2 worlds cannot be opened in 1.21.11 anyway. Migration is limited to the
  mod's own JSON/NBT under `world/customnpcs/` (quests, dialogs, factions, clones, scripts),
  which is portable and worth a converter in stage 2/3.

## 1. Package classification

Counts are from the 1.12.2 tree. "MC" means the file imports `net.minecraft*` or Forge.
Only 260/1,660 files (8.3k lines) are MC-free.

### A. Pure logic, reusable as-is or with trivial edits (~3k lines)
| Package | Files / lines | Notes |
|---|---|---|
| `noppes.npcs.constants` | 31 / 534 | 28 MC-free enums (EnumJobType, EnumQuestType…). Copy. |
| `nikedemos.markovnames` | 15 / 479 | Name generator; 1 file touches resources loading. Copy. |
| `noppes.npcs.api.{gui,interfaces,overlay,functions,constants,handler(/data)}` | ~90 | Pure interfaces. Copy in stage 5 (or earlier as contracts). |
| `noppes.npcs.api.entity.data(/role)` | 48 / 1.5k | Mostly MC-free interfaces. |
| `shared/client/gui/{listeners,util}`, `shared/common/util`, 6 files of `util` | ~20 | Small helpers. |

### B. Logic worth keeping, MC types need translating (~45k lines)
The algorithms and data models are reusable. NBT, entity and world types are swapped for
1.21 equivalents (`CompoundTag`, `ValueInput/ValueOutput`, `Codec`, `ServerLevel`…).
| Package | Files / lines | 1.21 notes |
|---|---|---|
| `controllers` + `controllers/data` | 95 / 20k | Quests, dialogs, factions, banks, mail, transport, recipes, clones, spawns. Heavy NBT; add Codecs. Saved state → `SavedData`. |
| `entity/data` | 21 / 6.9k | NPC stats/display/inventory/AI config. Becomes NPC entity save format. |
| `roles` (+companion, data) | 30 / 4.6k | Trader, follower, bank, transporter, jobs. |
| `ai` (attack, movement, target, selector) | 35 / 2.6k | `EntityAIBase` → `Goal`; logic transfers almost 1:1. |
| `command` | 17 / 3.4k | `CommandBase` → Brigadier. Subcommand logic reusable. |
| `schematics` | 6 / 1.3k | Legacy `.schematic` reader: block ids → state flattening table. Or `.nbt` structures. |
| `util` | 17 / 5.5k | Mixed; split helpers from MC glue. |
| `config` | 3 / 0.8k | → `ModConfigSpec`. |

### C. Minecraft-facing, rewrite (~140k lines)
| Package | Files / lines | 1.21 replacement |
|---|---|---|
| `client/**` | 364 / 82k | Biggest chunk. GUIs → `Screen`/`AbstractContainerScreen` + `GuiGraphics`. Models/layers → `EntityModel` + `EntityRenderState` + `LayerDefinition`. The custom-part system (horns, tails, legs, animation) becomes its own sub-project. |
| `shared/client/gui/components` | 36 / 8.4k | Noppes widget toolkit (GuiNpcButton, textfields, scroll lists). **Port this first in stage 4**, since every GUI depends on it. |
| `packets/{client,server}` | 318 / 19k | `CustomPacketPayload` records + `StreamCodec`, registered in `NpcNetwork`. Mechanical but large. |
| `mixin/**` | 121 / 4.1k | Most are accessor mixins working around private fields. In 1.21, replace with ATs, NeoForge events/hooks or `@Accessor` only when unavoidable. Expect < 30 to survive. |
| `entity` (+`old`) | 54 / 11k | `EntityNPCInterface` → `PathfinderMob` subclass + attributes; `entity/old` (legacy race aliases) → drop, handled by data migration. |
| `blocks` (+tiles, custom) | 34 / 5k | Blocks + `BlockEntity`; block metadata → blockstate properties. |
| `items` (+custom) | 34 / 4.5k | No metadata/damage values; NBT → data components; item model JSON → `assets/*/items/*.json`. |
| `containers` | 36 / 2.5k | `Container` → `AbstractContainerMenu` + `MenuType`. |
| `capability` | 4 / 87 | → Data Attachments. |
| `dimensions` | 3 / 1k | Runtime custom dimensions. 1.21 dims are datapack-driven; runtime creation needs a hack. **Defer or drop.** |
| `potions`, `fluids`, `recipebook`, `creativetab`, `CustomParticles` | small | MobEffect, FluidType, recipe JSON/serializers, CreativeModeTab. |
| `net.minecraft.*` shim classes | 4 / 0.9k | Back-ports of `FriendlyByteBuf`/`Component`. **Delete**, since they are native in 1.21. |
| `moe.plushie.armourers_workshop` | 39 / 1k | Armourer's Workshop 1.12 API copy. AW's 1.21 API differs. **Drop**; re-add as optional integration later. |
| root `noppes.npcs.*` | 25 / 6.1k | Event handlers, proxies, spawning. Split across stages 2 to 3. |

### D. Scripting API (~23k lines)
| Package | Files / lines | Plan |
|---|---|---|
| `api` interfaces | ~220 / 9k | Public contract. Keep names/packages. Swap MC param types for API types where they leak (`NBTTagCompound` → `INbt`, etc.). |
| `api/wrapper` (+data, gui, client) | 74 / 11k | Implementations, rewritten on 1.21 types. |
| `api/event` | 19 / 1.9k | Forge events → NeoForge `Event`/`ICancellableEvent`. |
| `controllers/scripts`, `ScriptController` | 6 / 1k | Already JSR-223 based and already probes GraalJS (`js.nashorn-compat`). |
| `client/gui/script` | 13 / 1.3k | Script editor GUI (stage 4/5). |

**Engine choice:** standalone **Nashorn 15.7** (`org.openjdk.nashorn:nashorn-core`, GPLv2+CPE,
runs on Java 15+) bundled with `jarJar`. It is a drop-in for existing scripts (`Java.type`,
`load`, Nashorn quirks). GraalJS (`js.nashorn-compat`) is the optional second engine: faster, but
~25 MB of extra jars. Keep the `IScriptExecutor` abstraction so both remain possible.

## 2. Staged plan

Each stage ends with something that runs (`./gradlew runClient`) and a commit.

### Stage 1: empty project that loads ✅ (build, dedicated server and client verified)
- MDG 2.0.148, NeoForge 21.11.48, Java 21 toolchain, Parchment 2025.12.20.
- `@Mod` common + client entry points, all DeferredRegisters wired (empty), payload
  registrar stub, `neoforge.mods.toml`, logo.
- **Exit:** `./gradlew build` succeeds; `runClient` reaches the title screen with Custom NPCs
  listed in the Mods menu; `runServer` starts.

### Stage 2: core NPC entity + registries
**2a ✅ (plan `docs/superpowers/plans/2026-11-08-stage-2a-npc-entity.md`):** constants + markovnames
copied; `EntityCustomNpc` (`customnpcs:customnpc`) with the `DataDisplay`/`DataStats` subset
(1.12.2 NBT keys: name, title, texture, show-name, size, max health, aggro range, regen, respawn
time, fire/drown/sun/fall/hide-body flags) and synced texture/size/title/show-name; humanoid
renderer with skin fallback; NPC Wand + creative tab. JUnit (`./gradlew test`) and GameTests
(`./gradlew runGameTestServer`) in place.
Moved to 2b and later: `burnInSun`, health/combat regen and respawn behaviour (fields round-trip
only), melee/ranged/resistances/rarity, `DataInventory`, `DataAI` and the `ai/**` goals (NPCs
only float and look around), spawn egg, the other items, the title line and full player model
(stage 4), wand edit GUI and right-clicking existing NPCs (stages 3/4), and the OBJ wand model.

**2b-1 ✅ (plan `docs/superpowers/plans/2026-11-08-stage-2b1-data-gear-factions.md`, design
`docs/superpowers/specs/2026-11-08-stage-2b-combat-design.md`):** every remaining `DataStats` key
plus `DataMelee`, `DataRanged` and `Resistances` (flat, 1.12.2 keys); `DataAI` with all keys;
`DataInventory` + `DropSet` (1.21.11 item format under the 1.12.2 keys); the faction subset of
`DataAdvanced`. The NPC holds and wears its gear through the vanilla slots (vanilla never drops it)
and vanilla equipment changes are kept; melee strength, walk speed and step height drive the
attributes. Factions: `FactionRegistry` (`SavedData`, 1.12.2 defaults) and per-player
`PlayerFactionPoints` (attachment, `copyOnDeath`) answering the 1.12.2 friendly/neutral/aggressive
questions. A default NPC stays harmless. These keys are data only; behaviour comes next.

**2b-2 ✅ (plan `docs/superpowers/plans/2026-11-09-stage-2b2-targeting-melee.md`):** `CombatHandler`
(aggressors, threat, priority target, hurt-resistance rule, 40-tick combat reset) and the synced
`Attacking` flag; target goals in the 1.12.2 order (clear target, vanilla hurt-by, closest target
through `NpcAttackSelector`: faction hostility, `AttackOtherFactions`, creative/spectator ignored,
`DirectLOS`, near-home rule); monsters go for `GetsAttacked` factions; damage intake (owner,
same-faction, friendly-player and suffocation damage refused; faction defence with `ThroughWalls`;
retaliation); melee per `DataMelee` (strength, delay, range, knockback, fire/potion effect); every
`EnumNpcTactics` tactic plus the `OnAttack` responses (panic, retreat, nothing), sprint and pounce;
`CalmdownRange` in HitAndRun. Combat GameTests run in a 33x33 arena with an in-level mock player.
Seams left: `getOwner()`/`isFollower()` (roles), `isKilled()` (2b-3), `AbstractTacticGoal.isRanged()`
(2b-4).
Follow-ups (user rulings after the 2b-2 review): a 0-damage hit does not provoke (no revenge target, no
aggressor); an AIDisabled NPC takes no target on any path. `AttackInvisible` (1.12.2 only saved it):
false, the default, means invisible entities are never targeted (selector, hurt-by, retaliation,
defence) and a target that turns invisible is dropped. `DirectLOS` is the 1.12.2 `canEntityBeSeen`,
ported as `EntityCustomNpc.hasLineOfSight` (so vanilla sensing, target goals and the tactics use it):
within aggro range (eye to eye), NORMAL needs a free line; DEAF never senses; BLIND and NONE need no
line; WARY/CALM/REALISTIC need a free line inside a 60 degree view cone, WARY/REALISTIC also sense
targets outside it by chance (always when close, never when far and sneaking); every mode but NORMAL
and NONE rolls a small chance for an invisible mob or player (user ruling; 1.12.2 tested
`EntityLiving`, which left players out). Not ported: 1.12.2's extra "opaque cube" block test (vanilla collider clip instead)
and the sleeping animation part of "sleeping" (animations stage; only dead counts). The client-side
DirectLOS debug render is stage 4.
Not ported (later stages): scripted NPC events, attack lines, animations.
**2b-3 ✅ (plan `docs/superpowers/plans/2026-11-09-stage-2b3-damage-death-respawn.md`):** damage type
`customnpcs:npc` (NPC melee, message id `npc`, never difficulty-scaled as 1.12.2 `NpcDamageSource`, so NPCs
hurt players in peaceful too); `Resistances` per damage message id with the 1.12.2 aliases, and the
`knockback` resistance scaling knockback; `ChanceBlockDamage` (1.12.2 side/hand table, default 2 % of
frontal hits): a blocked hit deals 0, returns false, plays the shield sound, pushes a melee attacker back
and still provokes; `PotionImmune`, arthropod poison immunity, `IgnoreCobweb`; `MaxHurtResistantTime` drives
the hurt window. `HealthRegen`/`CombatRegen` every 20 ticks; `BurnInSun`. The killed state (synced, the
replacement for the `isKilled()` seam): the body lies with the vanilla death tilt and red tint (as 1.12.2),
a lying hitbox, no goals, no damage, never targeted; `HideBodyWhenKilled` hides it and makes it
unclickable. Respawn per `SpawnCycle` (0 always, 1 day, 2 night; 3/4 remove the body, 4 also despawns)
once the wall-clock `RespawnTime` has passed (user ruling; saved as `KilledTime`, so an expired body
respawns on load); `reset()` restores health, combat, target, fire/effects and the start position
(same dimension only). Void damage resets a killed NPC. Drops: chance raised by the aggressors' luck and
looting, amount/damage rolled (by level when `TiedToLevel`), then by `LootMode`: ground (through
`LivingDropsEvent`; `doMobLoot` ignored, user ruling), into the attackers' inventories, or corpse loot
opened by right-clicking the body in a take-only vanilla chest menu: shared when no player took part,
else per player (UUID). User rulings: corpse loot is saved (`DeadLoot`), items are split in proportion to
each aggressor's share, XP (`MinExp`..`MaxExp`, max exclusive) drops at the NPC or is shared among player
aggressors by their summed damage (fixes a 1.12.2 bug), and the drop extras (`Availability`, enchant,
attribute and tag settings) stay data only until the stage 4 drop editor gives them a 1.21 format.
NPCs never use a held totem. Old `NpcInv`+`DropChance` saves load as drops and int item `Slot`s are kept
(2b-1 minors). Not ported: scripted death events, killed lines, death animations, the `TotalTicksAlive`
counter, `HomeDimensionId`, the corpse loot screen look (stage 4).
Deferred minors from 2b-3 (still open): hits in the death tick still run faction defence/targeting;
`die()` clears effects before `LivingDeathEvent`; XP shares floor per player; void damage revives
SpawnCycle 3/4 bodies during their removal; `LivingExperienceDropEvent` is not fired. (Fixed in 2b-4:
`customnpcs:npc` is in `#minecraft:panic_causes` and `#neoforge:is_physical`; `canDamage`'s non-living
window test now matches the hurt window.)
**2b-4 ✅ (plan `docs/superpowers/plans/2026-11-09-stage-2b4-ranged-projectiles.md`):** `EntityProjectile`
(`customnpcs:customnpcprojectile`, the 1.12.2 id, user ruling) carries the item it renders and the
`DataRanged` projectile settings: speed, damage, knockback, size (hitbox and render scale), area (explosion,
blocks broken only with `mobGriefing`, plus the effect on everything around), trail particles, gravity,
acceleration, glow, spin, stick (arrows and sticky 3D shots stick in blocks, wobble, fall out when the block
changes), fire/potion effect, hit and ground sounds (any sound id, resource-pack sounds too). Flight follows
1.12.2 (no air drag, 0.03 gravity, 0.8 in water, 1200-tick lifespan in the air and in the ground; the
shooter is immune for 25 ticks; shots pass through its friends and creative players). It saves under the
1.12.2 keys (`Item` in the 1.21.11 format, vanilla `Owner`, `inBlockState`). Damage type
`customnpcs:npc_projectile`: message id `thrown`, never difficulty-scaled (user ruling; 1.12.2 `thrown` did
0 to players in peaceful), tagged like vanilla `thrown`. User rulings: `pImpact` knockback is applied (vanilla
Punch; 1.12.2 never used it), the ballistic range cap only applies with gravity, a shot finds its thrower
again after a reload (1.12.2 only found players), `AimWhileShooting` stays data only until stage 4.
Shooting: the ranged half of `EntityAICustom` (the `isRanged()` seam): an NPC with an item in its projectile
slot shoots while the target is beyond `DistanceToMelee` and within `MaxFiringRange` (capped by the ballistic
reach), stops to shoot in RUSH/NONE, uses the 1.12.2 burst cycle (`FireRate` wind-up, `BurstCount` shots,
`minDelay`..`maxDelay`), `ShotCount` per volley, `Accuracy` spread, `FireIndirect` (1 lobs at under half
range, 2 also fires out of sight); the item is never used up. The renderer draws arrows with the vanilla
arrow model, 3D shots as the item model along the flight, flat shots as a camera-facing sprite.
Not ported (later stages): scripted ranged/projectile events, the soulstone callback, the aiming pose,
the `ProjectileLifespan` config.
Review fixes: a stuck shot whose block changes but still holds it stays stuck and despawns; area shots spare
the shooter and its friends (player-friendly over 1.12.2); no shot at a target the NPC dropped (HitAndRun
runs); the shot size is clamped to 1..50.
Deferred minors from 2b-4: accelerating shots stutter on the client (acceleration not synced); stuck tile
coordinates are saved as shorts; test gaps (friendly player in the line of fire, FireIndirect 2 reaching
the target, round trip of a stuck shot).
**Stage 2b ✅** (all four slices). Carried over from 2b:
- Deferred minors from 2b-1 (still open): `Faction.description` defaults to `""` instead of
  `{"text":""}`; `FactionRegistry` `lastId` can load as 0. (`DataAI.getMovingPath()` exposing the live
  `int[]` arrays was closed in 2c-2: it returns copies.)
- Checked by hand in `runClient` (2026-11-09): the 2a wand check, the 2b-1 gear render check and the
  2b-2 combat check.
- Manual `runClient` checks still owed (the user runs them at the end of the port): 2b-3 (death tilt and
  red tint, clean stand-up on respawn, hidden body, corpse loot chest is take-only and does not use the
  held item, corpse loot survives a reload, ground/XP drops, sun burning, shield sound on a blocked hit);
  2b-4 (an archer NPC shoots arrows drawn with the arrow model, tipped/spectral textures; a 3D item shot vs a
  flat sprite with `pRender3D` off; spin; glow in the dark; `pSize` scales the shot; stuck arrows wobble and
  stay; trail particles; fire, hit and ground sounds; an area shot explodes and splashes its effect; the
  NPC swings when it fires and switches to melee up close); 2c-1 (`StandingState` 1 body and head hold `Orientation`
  with no drift; 3 turns only the head inside its arc and the body stays; 4 the head follows you while the body
  stays; 0 looks around now and then and watches you; a right-clicked NPC stops and turns its head to you and food
  in hand is not eaten, while a name tag still works; walking into a default NPC does not push it and you bounce
  off; a displaced NPC walks back and stands still on its spot with no jitter; orientation survives a reload; an
  NPC moved to the Nether with `/execute in minecraft:the_nether run tp` comes back home); 2c-2 (a wanderer in a
  village stays inside its `WalkingRange`; two wandering NPCs meet, stop and face each other; a patrol over points set
  with the pather loops with `MovingPatern` 0 and reverses with 1; right-click a patrolling NPC mid-walk, then it
  resumes the point it was heading to); 2c-3 (`DoorInteract` 1 opens a door with its sound and it swings shut behind;
  0 grows the crack overlay over 12 s with zombie door hits, then breaks the door with particles; `CanSwim` NPCs bob
  at the surface, with it off they sink and walk the bottom; `FindShelter` 0 NPCs walk into a house at night and in
  rain; a `FindShelter` 1 NPC stays in the shade at noon; a zombie riding a `MountControl` NPC steers it smoothly with
  no client jitter; a player riding an NPC does not steer it; a killed rider falls off); 2c-4 (a flying NPC glides
  smoothly with no client jitter and faces where it flies; it hovers in place when idle; it lands on its home spot; a
  swimming NPC moves smoothly underwater and does not bob up; a swimmer on land sinks slowly to the ground; an NPC
  pressed against a ladder does not climb it; a flying NPC in a 3-high room stays inside while wandering; a flyer
  clicked mid-flight drifts 1-3 blocks before stopping (1.12.2, kept)); 2d-1 (`/noppes` tab-completes its
  subcommands, NPC names, faction ids and names, and slay types; an NPC made with `/noppes npc Bob create` appears
  centred on your block; `/noppes config freezenpcs true` stops NPCs in place with no client jitter; a frozen NPC
  shows no visual glitch in its limbs or animation, since the frozen `aiStep` skips the limb animation update); 2d-2
  (`/noppes clone` completes its tabs and clone names; a clone copied from a real 1.12.2 world's `customnpcs/clones/`
  folder spawns with its skin); 2d-3 (the new-quest, kill/craft progress, completed and finished chat lines and the
  faction-point lines show translated, with their colours; `/noppes quest` completes quest ids and titles and
  `/noppes dialog` dialog ids; a real 1.12.2 world's `customnpcs/` folder copied in shows its quests in
  `/noppes quest list` and its dialogs in `/noppes dialog list`, and a returning player keeps their read dialogs,
  active quests with their counts, finished quests and faction points); 2d-4 (the `/moneynpc` replies show translated,
  with their colours and the `€`/`₱` symbols; the transporter chat lines (`transporter.go.way`,
  `transporter.hover.not.money|not.item`) show translated; a real 1.12.2 world's `customnpcs/` folder copied in shows its locations in
  `/noppes transport list`, its banks in `/noppes bank list`, and a returning player's balance in `/moneynpc get` and
  mail in `/noppes mail list`; cross-dimension travel passed as a GameTest, so it needs no manual check); 2d-5 (the
  waypoint, border, redstone (on and off textures), mailbox (three types, rotation) and carpentry bench render and
  drop correctly, the mailbox and bench models being placeholders; soulstone and tool icons and tooltips show (a filled
  stone shows the entity name, the cloner its clone name); `/data merge block <pos> {LocationName:"Town",LocationRange:5}`
  and `{BorderAvailability:{OnlyGM:1b}}` work from chat; the border's action-bar message shows translated; the
  teleporter jump feels right and never breaks blocks in survival; the teleporter's right-click does not swing or jump
  (R10); opening a door or pressing a button with the teleporter in hand does not jump; the pather's chat lines show translated; the pather's cross-level case (Task 7 dropped its GameTest, a nether
  entity never ticks in a GameTest server); the empty soulstone does not trigger vanilla interaction (villager trade,
  animal feeding) on the client; tool clicks on an attacking NPC are claimed (R9)); 2d-6 (NPC chat lines show as `<name>: text` with colours and
`{player}` replaced, and their sounds play; a farmer shows the crop in its hand while carrying and swings when it
harvests; a healer swings and looks at its target; a follower walks smoothly behind its leader and teleports with no
visual glitch; a chunk loader keeps redstone running in its 3×3 chunks after you fly away; `/data merge entity
@e[type=customnpcs:customnpc,limit=1,sort=nearest] {NpcJob:3,GuardTargets:["entity.Zombie.name"]}` works from chat; a
bard NPC is silent (stage 4)).
**Stage 2c (movement AI, design `docs/superpowers/specs/2026-11-10-stage-2c-movement-design.md`):**
**2c-1 ✅ (plan `docs/superpowers/plans/2026-11-10-stage-2c1-standing-home-interaction.md`):** the home point (start
block + `PositionOffsetX/Z / 10`, height from the 1.12.2 collision scan, cached 20 ticks) and home dimension
(`HomeDimension` string, wins; 1.12.2 `HomeDimensionId` int for the vanilla three; an unknown dimension never
teleports); `reset()` and the return take an NPC home across dimensions (closes the 2b-3 "same dimension" ruling);
paths reach `NpcNavRange` 32 without widening targeting. `StandingState` 0-4 and `Orientation` through the 1.12.2
look and watch-closest goals (the vanilla look goals are gone); the body yaw is synced while held (types 1, 3, 4).
Idle NPCs refuse entity shoves and jumps (`isWalking`), `CanBeCollide` off neither pushes nor is pushed; knockback
and explosions still move them. The 1.12.2 return goal for standing NPCs (walk back at ×2, intermediate points,
5 retries, straight finish that snaps on the spot, teleport when no path or after 600 ticks), the combat leash
(2 × `AggroRange` from the fight start, then back to the fight start and home), panic/retreat/riding exceptions.
Right-click: a live NPC stops and looks at the player (2 s, up to 9 s while the player stays within 12 blocks), not
while fighting, without `stopAndInteract`, or for a player its faction is aggressive to; the client claims the click.
User rulings (2026-11-10): leash measured from the fight start; the 600-tick give-up teleports; `AIDisabled` NPCs
still stand, look, return and stop for clicks (only vanilla `NoAI` blocks it, 1.12.2); body held for types 3/4 on the
client; stale interaction partners cleared only after 9 s; unknown home dimension never teleports; home height cached.
Fixed 1.12.2 bugs: a falling or knocked-up NPC was teleported home (no path in mid-air); every NPC counted as
interacting for its first 2 s; an NPC beside a raised spot (step, counter) never climbed back (review fix).
Deferred minors from 2c-1: the home height uses the whole block shape's top (edge offsets next to a fence can raise
it); `isInHomeDimension()` allocates per call; a misplaced Javadoc; the client ignores `CanBeCollide` for the local
player; a partner in another dimension is measured by raw coordinates; the leash re-anchors under repeated hits
(1.12.2); pre-existing 2b-3 test flakes (`spawn_cycle_day_respawns_by_day` wall-clock double read,
`exit_kill_loot_xp_respawn` orb scatter).
**2c-2 ✅ (plan `docs/superpowers/plans/2026-11-10-stage-2c2-wander-moving-paths.md`):** `MovingState` 1 wanders to
random points inside `WalkingRange` of home (a short step or home itself near the edge; `WalkingRange` 0 = anywhere
within 32 blocks), resting as long as in 1.12.2 with `MovingPause` (1 goal check in 120, as 1.21 checks goals
every 2 ticks where 1.12.2 did every 3), not while riding, interacting or idle 100+ ticks (vanilla's idle
counter, so only natural-spawn NPCs freeze with no player near). With `npcInteracting` it sometimes walks up to a
nearby NPC (1 in 6 / 1 in 16); within 3.5 blocks both stop and face each other. `MovingState` 2 walks
`MovingPathNew` (point 0 is always the start position) in loop (`MovingPatern` 0) or back-and-forth (1) order, waiting at
each point as long as in 1.12.2 with `MovingPause` (1 check in 60), 3 retries per point, reached within √3 of the block centre; a fight (unless `OnAttack` 3),
a click or a settings change makes it resume the same point. The return goal gained its wander (outside the
`WalkingRange` box) and path (current point beyond 32 blocks) branches. `DataAI` has the 1.12.2 path helpers;
`getMovingPath()` returns copies; stepping `MovingPos` never rebuilds the goals.
User rulings (2026-11-10): wander targets stay inside `WalkingRange`; placed wanderers keep wandering with no player
nearby (natural-spawn ones still freeze); back-and-forth paths visit the far end once (`2n − 2` cycle, an old
out-of-cycle `MovingPos` wraps); a path NPC resumes its point after any interruption; reach measured to the block
centre; a meeting needs neither faction to hate the other, never a killed body; riding NPCs do not walk their path;
kept as 1.12.2: `WalkingRange` 0, `AIDisabled` NPCs still wander/patrol, after a reload the NPC moves on to the point
after the saved `MovingPos`, the "... ... ..." meeting line waits for stage 3/4.
Fixed 1.12.2 bugs (executor rulings): a falling NPC burned its path retries in mid-air and skipped the point; vanilla's
default path accuracy stopped a block short of the point (1.12.2 walked onto it). Review fixes: the `MovingPause` odds were scaled to
1.21's 2-tick goal checks; a short path point in a save is skipped instead of failing the load (which dropped the
NPC).
Deferred minors from 2c-2: the near-edge wander step keeps 1.12.2's integer range test (up to range + 0.99); a meeting
partner behind a wall is held as interacting up to 9 s (1.12.2); `setMovingPath` of an empty list leaves the path empty
until the start position is set again; `NpcAttackSelector.nearHome` measures to the point's block corner and clones it
per check (pre-existing).
**2c-3 ✅ (plan `docs/superpowers/plans/2026-11-11-stage-2c3-doors-water-shelter-mounts.md`):** the 1.12.2 water goal
replaces vanilla's float goal: an NPC in water or lava floats with `CanSwim` (any depth) or when pressed against a wall
(so non-swimmers climb out), else sinks; `AvoidsWater` on keeps the vanilla water malus, off (default) walks through
water. `DoorInteract` 1 opens wooden doors and closes them behind (vanilla open-door goal), 0 breaks them in 240 ticks
with the crack overlay, zombie door sounds and particles, only with `mobGriefing` (vanilla break-door goal, no
difficulty gate), 2 neither; paths go through closed doors only with 0/1 (set on every goal rebuild); ground navigation
only. `FindShelter` 0 walks to a dark covered spot within 10 blocks at night or in rain when exposed or in light 8 or
less; 1 avoids sunlit paths by day (vanilla restrict-sun, empty helmet) and walks into the shade when under open sky;
the return goal waits while the home is exposed. 1.12.2 `getBlockPathWeight` is the NPC's walk-target value (dark
spots for shelter; random walk targets prefer lit spots, as 1.12.2). A mob rider steers an NPC only with `MountControl`
(players never); a killed NPC drops its rider and leaves its mount (closes the 2b-3 ruling "a killed body stays
mounted").
User rulings (2026-11-11): door-busting plays the zombie door sounds (1.12.2 fired the jukebox event id); the return's
shelter check reads the home block by floor; door goals need a ground navigation; kept as 1.12.2: non-swimmers still
plan paths across water, night shelter seekers in a dark covered spot keep moving between dark spots, the return is
skipped while the home is exposed (before the combat leash), `AIDisabled` NPCs seek no shelter but use doors, riders
stay on underwater.
Fixed 1.12.2 bugs: `FindShelter` 0 never ran in the overworld (`hasSkyLight` where `hasNoSky` was meant); door busting
ignored `mobGriefing`.
Review fixes: the shelter goal stays out of fights (1.12.2 ran it beside the attack; in 1.21 it would have cut the
fight off); a steering rider's goal rebuild sets its own navigation, not its mount's.
Deferred minors from 2c-3: a `DoorInteract` change keeps the current path (1.12.2 dropped it with the navigator), so
an NPC switched to 2 mid-walk presses against the door until stuck detection gives up; the shelter search allocates
`BlockPos`es every goal check; test gaps (the steering test passes with vanilla's ungated control, a riding NPC's own
combat/shelter steering and a plain dismount are untested).
**2c-4 ✅ (plan `docs/superpowers/plans/2026-11-15-stage-2c4-flying-swimming.md`):** `MovementType` 1 (flying) and 2
(swimming) work at runtime. Changing the type swaps the navigation and move control on the next goal rebuild (ground,
`NpcFlyingNavigation`, vanilla water-bound navigation); the navigation is replaced only when its kind changes, so a
path in progress survives unrelated changes. Flyers hover (no gravity), glide at the normal speed, take no fall damage,
land on their home spot when returning and wander at a random height up to 0.75 x `WalkingRange` above home (7.5 at
the default 10). Review fix: the target column is scanned from home height, skipping ground and hills, and the height
is capped below the first block above it; targets above the roof of the flyer's own home column are refused
(`WalkingRange` 0 wanders at home height, as 1.12.2); a flyer switched to ground falls and lands. Swimmers breathe underwater, ignore
currents, swim through water only, sink at a constant 0.15 a tick out of water and stay put on land. Flyers and
swimmers get no water, door or restrict-sun goal and keep the shelter goal. `canFly()` is true for both types
(1.12.2).
User rulings (2026-11-16, all five proposed rulings approved): the navigation is swapped only when its kind changes
(1.12.2 built a new one on every `updateTasks`, each settings change, dropping the path); `NpcFlyingNavigation`
counts any non-solid block as a stable destination, since vanilla's flying navigation wants a block to stand on and
found no random target; `canBreatheUnderwater` is true for swimmers or with `CanDrown` off; swimmers get water malus 0 while ground and flying NPCs keep the 2c-3
`AvoidsWater` rule; kept as 1.12.2: no NPC climbs ladders or vines, ground NPCs included (1.12.2 `isOnLadder` was false
for every NPC; vanilla would let them), flyers ignore the speed modifier (returning at x2, sprinting and panicking fly
at the normal pace; the unused `FLYING_SPEED` attribute is not ported), swimmers also take no fall damage and do not
trample farmland, a flyer's home is on the ground under its start block.
Controller rulings (execution): `canFly`, `canBreatheUnderwater` and `isPushedByFluid` are null-safe, because the
`Entity` constructor calls them before the NPC's data exists; `flyer_takes_no_fall_damage` tracks the lowest health
seen (NPC health regenerates); `flyer_flies_to_mid_air_point` uses a 2-point path (a 1-point path is ignored);
`flying_wanderer_stays_aloft_within_range` bounds the horizontal distance at `WalkingRange` + 2 (flyers carry momentum
past the target) and runs with `MovingPause` off (with it on, 2-3 wanders could all roll low); the low-ceiling test
allows +-12 blocks (it was 7 in the plan, then 10).
Fixed 1.12.2 bugs: none found.
Review fixes (2c-4): (F1) a flyer's wander height is capped below the first block above the ground of the target
column, because an uncapped height above a roof made the pathfinder route out of the room and over it (this explains
the 11.4-block excursion of a range-8 flyer under a +3 ceiling seen earlier). Round 2: the scan starts at the NPC's
home height, not at the target (a random target can lie on top of the roof), skips ground and hills in the column,
and caps below the first block above it; a column solid up to the wanted height keeps the target's height. Round 3:
a wall column is solid up to the roof, so a target on top of it counted as a hill; the home column is now scanned
too, and a target whose height would reach above the first block over home is refused (`canUse` returns false and the
goal re-rolls later). Side effects: outdoor flyers stay under tree canopies and overhangs over open columns, and a
flyer homed under a roof, awning or tree never wanders above it; a home with nothing above is unaffected. The
deterministic `flying_wander_height_*` tests go through `NpcWanderGoal.flyingWanderY`;
`flying_wanderer_stays_inside_low_room` is only a guard (the barrier lid and its +-11 roof already bound it);
(F2) a killed flyer or swimmer falls to the floor (`canFly()` is false while killed; 1.12.2 left it hanging); (F3)
swimmers ignore only water currents, lava still pushes them (1.12.2 overrode `isPushedByWater` only); (F4) `swimmer_swims_to_point_in_water` now fails after 400 ticks.
Deferred minors from 2c-4: `NpcFlyingMoveControl.tick()` is covered only through the flight tests;
`flyer_flies_to_mid_air_point` needs a 2-point path; `pathNpc` lifts point 1 by `.above()` and the swimmer spawn
offsets duplicate `feet(-3, -3)`; `type_switch_mid_walk_keeps_walking` passes without the
`navigation.stop()` before the swap (the old navigation is discarded and the new one starts empty, so the stop is only
tidiness); on a slab-floor home the floor is found 0.5 above home, so in a 2-high slab room the head can overlap the
roof; minor test readability and import order nits. Known flakes (one-off, passed on rerun):
`pausing_wanderer_starts_at_1122_pace` (126 > 125 once) and `exit_ranged_npc_shoots_then_switches_to_melee`.
**Stage 2c ✅.** Left for later stages: scripted movement and the API (stage 5+), the NPC edit GUIs for the AI
settings (stage 4), the client-side model and animation parts (stage 4), and the open manual `runClient` checks
below.

**2d-1 ✅ (plan `docs/superpowers/plans/2026-11-16-stage-2d1-noppes-command.md`):** the `/noppes` command in
`noppes.npcs.command`. `help [command]` lists the ported subcommands the sender may use. `npc <name> create | delete |
reset | home [pos] | name <text>` finds NPCs through the registered `NpcNameArgument` (`string()` rejects `%`).
`faction <players> <faction> add | subtract | set | reset | drop [points]` edits the points of online players.
`slay <types...> [range]` removes entities without drops. `config freezenpcs [true|false]` freezes every NPC. The
wand and the command share `NpcSpawner.spawnAt`. Not ported: `npc owner` (needs roles), `npc visible` (needs the stage 4
renderer), `clone` (2d-2), `dialog`, `quest`, `script`, `scene`, `schematics`, `mark`, `players`, `dimensions`,
`heapanalyzer`, and every `config` subcommand except `freezenpcs`.
User rulings (2026-11-16, all eight approved): (1) every subcommand except `help` needs gamemaster level 2, as the wand
does; 1.12.2 let any creative player count as level 2, and the `NoppesCommandOpOnly` config waits for the config port;
(2) `<name>` is one word or a quoted name, matched ignoring case, with `_` or `%` standing for a space; the nearest match
within 80 blocks in the source's level is used; (3) `npc create` centres the NPC on the source's block (1.12.2 used the
block corner) with yaw 0 and spawn reason `COMMAND`, and turns `%` into a space; (4) `npc home` also sets the home
dimension to the NPC's level, so an NPC whose `HomeDimension` points elsewhere does not teleport to coordinates meant
for this dimension; (5) faction `add` and `subtract` apply the signed amount and clamp the total at 0, `set` clamps at
0, `reset` stores the faction default, `drop` removes the entry, `<faction>` is an id first and then a name, players are
online players only (selectors work), and each subcommand replies once per player; (6) `slay` takes type words
(`all`, `mobs`, `animals`, `items`, `xporbs`, `npcs`, or an entity type id) and an optional range (default 120),
never removes players or tamed pets, spares horses with `animals`, removes NPCs only with `npcs`, and errors on an
unknown type; (7) `freezenpcs` is not saved and is cleared on `ServerStartingEvent`; a frozen NPC runs no `aiStep`
(no goals, movement, gravity, regen or respawn) and refuses damage except `#minecraft:bypasses_invulnerability`
(void, `/kill`); (8) the commands in the list above are left out.
Fixed 1.12.2 bugs: `create` turned `%` into a space but the lookup accepted only `_`, so `Bob%Smith` was never found
again; a stale `selectedNpc` field kept an NPC after a failed call; faction `subtract` did nothing and `add -5` was a
no-op because the amount was clamped to 0 or more; a faction total of 0 or less removed the entry, so it read back as
the default; only `add` and `drop` replied; `slay` ignored typos silently and logged a stack trace when the last word
was not a number; the freeze flag survived between singleplayer worlds in one session
and froze even void damage, so `/kill` could not remove a frozen NPC.
Controller rulings (execution): `NpcNameArgument` is registered through a `DeferredRegister<ArgumentTypeInfo>`, because an
unregistered argument type makes `ClientboundCommandsPacket` throw for ops and the singleplayer host; faction tests
select the mock player with a unique `@a[tag=...]` selector, since `EntityArgument.players()` rejects UUID selectors;
`faction_points_change_npc_attitude` uses a survival player, because the mock player from
`makeMockServerPlayerInLevel` is creative and never aggressed. The exit tests give each NPC its own name
(`ExitGuardFight`, `ExitGuardTrip`) because tests share one level, and `exit_configured_npc_fights` renames the NPC
through its random name with spaces written as `_`.
Review fixes (2d-1): (T1) the registered `NpcNameArgument` and a command-tree sync test; (T3) the attitude test asserts
`FactionChecks.isAggressiveToPlayer` with a survival player; (T5) `FreezeResetEnvironment` clears the freeze flag in
setup and teardown, so an aborted freeze test cannot leave NPCs frozen for later batches.
Final-review fixes (2d-1): `CmdNpc.nameMatches` now also accepts the argument as written, so a literal `_` finds
`Guard_1` (`_` and `%` still also match a space); `npc <name>` suggests the NPCs within 80 blocks with spaces written
as `_` (quoted when `_` cannot spell the name); `slay` completes the last word of its greedy string; `help <command>`
suggests the names the sender may use; `EntityCustomNpc.tickDeath` skips the respawn check while frozen (ruling 7),
checked in `freeze_stops_ai_and_damage` with a wall-clock window longer than the 1 s respawn time;
`exit_default_npc_schedules_respawn` allows a 5 s wall-clock margin. Decided by the user (2026-12-08): `slay` spares armor
stands for `all` and every keyword, and only an explicit `armor_stand` type id removes them, a departure from 1.12.2
(where `all` removed them as `EntityLivingBase`); checked in `slay_all_spares_armor_stands`.
Exit tests: `data_merge_moving_state_wanders`, `data_merge_movement_type_flies`, `summon_with_ai_nbt_flies`,
`data_merge_keeps_health_and_home`, `exit_configured_npc_fights`, `exit_configured_npc_round_trip`. All six passed on
their first run, so they are guards over 2b/2c behaviour. Mutation checks: both load mutations (skipping the
`MovingState` load and skipping the `FactionID` load) were run together, and the per-test attribution (wander and
round-trip for `MovingState`, fight and round-trip for `FactionID`) comes from what each test checks. Skipping
`applyAi()` in `readAdditionalSaveData` fails nothing, because every `DataAI` setter that changes a value already
triggers the rebuild.
Deferred minors from 2d-1: quoted empty name `""` creates a nameless NPC; `NpcNameArgument` has no `getExamples()`;
`HELP` is a public mutable static; `npc home` and `name` have no not-found, `~ ~ ~` or reply tests; the denied-permission
test asserts only that an error occurred; no gamemaster/help GameTest for `faction`; `faction` accepts `+1` as an id;
`lastId` is not lowered on `remove`; `getsAttackedFactionDrawsMonsters` registers faction 77 and never removes it; no
`slay all` GameTest (players, tame pets and NPCs spared), tame-horse or default-range test; `slay` suggestions
rebuild the registry list per request, and a typed non-living
id is accepted and matches nothing; some tests leave entities behind when an assertion fails early; the tick-61
re-freeze run result is unchecked; `survivalServerPlayer` copies the `makeMockServerPlayerInLevel` construction and
may drift on NeoForge updates; fully-qualified names and import order nits. Known flakes while building 2d-1, green
on re-run: `exit_kill_loot_xp_respawn` and `flying_wanderer_under_low_ceiling_is_unharmed`.
**2d-2 ✅ (plan `docs/superpowers/plans/2026-12-09-stage-2d2-clones.md`):** clones, server half. `noppes.npcs.clone`:
`CloneText` parses and writes the 1.12.2 `NBTJsonUtil` text format, `CloneStore` keeps `<world>/customnpcs/clones/<tab>/<name>.json`
(atomic `.json_new` write, `cleanTags` on save and spawn), `LegacyCloneUpgrader` turns 1.12.2 data (data version 1343,
a file without a top-level `DataVersion`) into what the 2b load code reads. `/noppes clone add <npc> <tab> [cloneName] |
del <cloneName> <tab> | list <tab> | spawn <cloneName> <tab> [pos] [newName] | grid <cloneName> <tab> <length> <width>
[pos] [newName]`, tabs 1-9, gamemaster level. Not ported: the mob cloner item and GUI, clone packets, the `ICloneHandler`
API, clone spawner jobs, `CloneSpawnData`, soulstones, the mounter, the pre-1.12 `clonednpcs.dat` migration.
User rulings (2026-12-09, all nine approved): (1) the 1.12.2 text format and layout are kept for native files too,
marked by a top-level `DataVersion`, so one folder holds old and new clones and can be copied either way; (2) vanilla
DataFixer (`ITEM_STACK`, 1343 to current) upgrades every item compound, an explicit key map handles the rest, and
vanilla `LivingEntity` keys 1.21.11 cannot read are dropped and logged (a 1.12.2 potion effect on a saved NPC is lost);
(3) loading never rewrites a 1.12.2 file, only `add` writes, and it writes native data; (4) `add` saves only the nearest
matching NPC; (5) `<pos>` is a vanilla `BlockPosArgument`, the `world:x,y,z` form is replaced by `/execute in
<dimension> run noppes clone ...`, and the 0,0,0 refusal is gone; (6) a spawned clone stands centred on its block with
yaw 0, start position = that block, home dimension = the source's level, spawn reason `COMMAND`; (7) `grid` is capped
at length and width 1-32, and each column searches 2 below to 8 above the target for a solid block with a non-solid
block above it, else uses the target; (8) names keep their case on disk, lookups ignore case and use the 2d-1 `_`/`%`
rules, and a name is rejected (`Invalid clone name "<name>"`) if empty, over 64 characters, or holding anything but
letters, digits, space, `_ - . ' ( )` (colour codes stripped first, `.` and `..` invalid), with every path checked to
stay under the root; (9) the not-ported list above.
Key mapping 1.12.2 to 1.21.11 (the port's 2b load code already reads every 1.12.2 CustomNPCs key under its old name,
including the old shapes, so no CustomNPCs key is renamed): `Weapons[]`, `Armor[]`, `NpcInv[].Item` and inline
`NpcInv[]` items go through the DataFixer `ITEM_STACK` with `Slot` kept (an item `ItemStack.CODEC` still rejects, such as
one from a mod that is not installed, is removed and logged); empty stacks (`minecraft:air` / `Count` 0) are removed
unlogged; `Attributes`, `ActiveEffects`, `HandItems`, `ArmorItems`, `HandDropChances`, `ArmorDropChances`, `UUIDMost`,
`UUIDLeast`, `Dimension`, `FallDistance`, `Leashed`, `Leash`, `Passengers`, `ForgeData`, `ForgeCaps`, `ModRev`,
`TotalTicksAlive` and `AWModItems` are dropped and logged; `Pos`, `Motion`, `Rotation`, `UUID`, `Riding`, `StartPosNew`,
`StartPos`, `MovingPathNew`, `HomeDimension(Id)` and the transporter and item-giver ids go through `cleanTags`; the
entity id `customnpcs.` becomes `customnpcs:`; every other vanilla key (`Health`, `Fire`, `Air`, `CustomName`, `Tags`,
`NoAI`, ...) is kept because 1.21.11 reads it under the same name; keys of systems not ported yet (lines, sounds, roles,
scripts, transform, animation) stay in the file, unlogged, for the stage that ports them; the job keys are read since 2d-6 (bard, puppet and builder keep theirs).
Fixed 1.12.2 bugs: a tab that was not a number silently became tab 0 and logged a stack trace (now a Brigadier integer
error); `spawn` and `grid` refused position 0,0,0; `add` wrote every same-named NPC in range to one file, so the last
write won; `del` threw an untranslated `message.mod.error`; `%` and `_` were handled differently by `add` and `spawn`.
Controller rulings (execution): `CloneStore.read` and `delete` also accept a name that is an exact entry of `list(tab)`,
so an old 1.12.2 folder with names ruling 8 forbids still spawns (still root-confined); `list` sorts case-insensitively
with natural order as the tiebreak, so `Bob` precedes `bob` and `resolve("BOB")` is deterministic; the 1.12.2 fixture
lives in `src/main/resources/data/customnpcs/gametest_fixture/clones/` because GameTests run from the main source set;
every test uses its own clone and NPC name (`GtGridA`, `GtSpawnB%New`, ...); CustomNPCs keys of unported systems and
the vanilla keys 1.21.11 cannot read (`HandDropChances`, `Leash`, `Passengers`, ...) are handled as the table says;
1.12.2's `ModRev` < 18 data fixes are not applied, as in the port's world load; `grid` returns the copy count and `spawn`
returns 1; `CloneStore.write` throws the checked `InvalidNameException` and `IOException`.
Review fixes (2d-2): (T4) `tab_out_of_range_is_an_error` mutation-checked (tab bounds `integer(0,10)` fails it) and
`list_shows_saved_clone` asserts with `contains`, never the result count, since tests share the tab folder in parallel.
Exit test: `exit_clone_round_trip_keeps_npc` (an NPC set up by 2d-1 commands and `/data merge`, saved with `clone add`,
spawned 8 blocks away with `clone spawn`: the copy's home is its spawn block, its `MovingState`, faction and sword
survive, it hurts a survival player within 200 ticks, then wanders more than 1.5 blocks within 600 ticks; registered in
a long-running batch because the arena's 400-tick budget is too short). It passed on its first run, so it is a guard.
Mutation checks: dropping `StartPosNew`/`StartPos` from `cleanTags` alone fails nothing, because `spawnClone` sets the
start position itself, so the two defences cover each other; dropping both fails `exit_clone_round_trip_keeps_npc` and
`spawn_reproduces_clone` (the copy walks back to the original's home).
Final-review fixes (2d-2): `spawn` and `grid` refuse a clone of an entity other than a CustomNPCs NPC (1.12.2 could
clone a zombie) with `Clone "<name>" is not a CustomNPCs NPC (<id>)` and spawn nothing; a 1.12.2 model NPC id
(`customnpcs:npcvillager`, ... from 1.12.2 `CustomEntities`) spawns as the custom NPC with one warning naming the lost
model (`spawn_refuses_non_npc_clone`, `spawn_legacy_model_clone_as_npc`, JUnit `entity_kind_by_id`);
`spawn_reproduces_clone` compares the whole saved tag of the original and the copy (minus `OnGround` and
`HurtByTimestamp`) and found no round-trip loss; a malformed `NpcInv` entry is reported
(`malformed_drop_entry_is_reported`); `cleanTags` also removes `leash`, `fall_distance`, `Fire`, `HurtTime`,
`last_hurt_by_player`, `last_hurt_by_player_memory_time`, `last_hurt_by_mob` and `ticks_since_last_hurt_by_mob`; clone
names that are Windows device names (`CON`, `com1`, `con.txt`, ...) or start or end with a space are invalid;
`CloneText.parse` skips one leading byte order mark; clone-name completion lists each tab folder once
(`CloneStore.resolve` over a listed name list); `DROPPED_KEYS` is unmodifiable; `CmdClone` Javadoc updated.
Deferred minors from 2d-2: `1.12.2` parser leniency (`5.5ff` and `1dd` are accepted); an int, byte or long `ListTag`
reads back as an array tag (as 1.12.2 inferred); `.json_new` is left behind when the write or the move fails; the
`IOException` to `SAVE_FAILED` path is untested; `read` catches `RuntimeException` without logging the cause; no test for
`read` or `delete` of a colour-coded name; the fixture lacks about a dozen `DataStats`/`DataAI`/`DataAdvanced` keys and
the puppet, model and animation keys of the full 1.12.2 save; dropped-key warnings are logged per upgrade call, not
per copy of a `grid`, and the housekeeping keys (`ModRev`, `UUIDMost`, ...) are logged at WARN on every spawn of a
1.12.2 clone; native data written at an older `DataVersion` is not upgraded (waits for the next Minecraft bump); a `grid` copy that fails after the first is skipped with a warning and left out of the reply
count; a `SimpleCommandExceptionType` is built per failure in `CmdClone`; `del` suggestions scan every tab;
`spawn` and `grid` branches repeat the argument nesting; fully-qualified names in `NpcCloneGameTests` and import order
in `CmdClone`. Known flakes seen while building 2d-2 (green on re-run): `day_shelter_seeker_finds_shade` (once) and
`data_merge_moving_state_wanders` (once, in a mutation run).
**2d-3 ✅ (plan `docs/superpowers/plans/2026-12-11-stage-2d3-dialogs-quests.md`, design
`docs/superpowers/specs/2026-12-11-stage-2d3-dialogs-quests-design.md`):** dialogs and quests, server half.
`noppes.npcs.dialog` (`Dialog`, `DialogOption`, `DialogCategory`, `DialogRegistry`, `PlayerDialogData`) and
`noppes.npcs.quest` (`Quest`, `QuestObjective`, `QuestCategory`, `QuestRegistry`, `StoryUpgrader`, `PlayerQuestData`,
`PlayerQuests` for start, progress, completion and turn-in, `QuestEvents` for kills, crafts, the item/dialog poll and the
login import, `LegacyPlayerImport`); shared file code in `noppes.npcs.util` (`NpcFiles`, `LegacyItems`, `CategoryFolder`,
`CategoryRegistry`), which the clone code now uses too. Files: `<world>/customnpcs/dialogs|quests/<category>/<id>.json`
in the 2d-2 text format, loaded on `ServerStartingEvent`; player progress in the `dialog_data` and `quest_data`
attachments (and the 2b `faction_points`) under the 1.12.2 keys, plus `legacy_import` (when the 1.12.2 player file
was imported), all copied on death. `/noppes dialog read|unread <players>
<dialog> | reload | list [<category>]` and `/noppes quest start|finish|stop|remove <players> <quest> | objective <player>
<quest> [<objective> [<value>]] | reload | list [<category>]`, gamemaster level; `<quest>` is an id or a title (quoted)
and tab-completes both. Player messages are translatable keys with the 1.12.2 English in `en_us.json`.
User rulings (2026-12-11, all thirteen approved): (1) no `SavedData`: the 1.12.2 folders are the store (id = file
name, `reload` re-reads them) and progress lives in player attachments, so a world backup must include `customnpcs/`;
(2) lossless files: each model keeps its whole compound and writes back every key it does not read (availability,
mail, sounds, textures, compass, completer NPC...); (3) 1.12.2 files are upgraded in memory and never rewritten by
loading, items through the shared DataFixer path, an item that fails is removed and logged with file and path; saving
writes native data with `DataVersion`; (4) `Instant` quests are turned in on the server at completion (1.12.2 asked the
client), `Npc` quests stay completed until an NPC turn-in exists or `quest finish`; (5) rewards `ALL` and `RANDOM_ONE`
as 1.12.2 (drop chance raised by the 1.12.2 luck curve), `ONE_SELECT` gives no item until its screen exists, money,
donat and mail rewards are skipped with one log line until 2d-4; XP, faction points, the quest command (server source
at the player, `@p` = the player) and the next quest work; (6) progress: `KILL`/`AREAKILL` on `LivingDeathEvent` (the
player, or the owner of a tamed killer or NPC), `CRAFT` on `ItemCraftedEvent`, `ITEM` (and `DIALOG`) by a poll every 20
ticks for players with such an objective, and every active quest checked every 200 ticks (the 1.12.2
`ServerTickHandler` cadence) so a complete `Instant` quest is never left unturned-in, `LOCATION` and `MANUAL` by `quest objective` only; (7) kill targets match the
entity type id, its path or the display name ignoring case, `TargetPart` a substring, `TargetTitle` an NPC title, and
`CompassData.Dimension` -1/0/1 limits the objective to the nether/overworld/end (below -1 anywhere, other ids never);
(8) `IgnoreDamage` ignores only `minecraft:damage`, `IgnoreNBT` every component; (9) at a player's first login after
this slice, `customnpcs/playerdata/<uuid>/<name>.json` (any name, newest wins) or `playerdata/<uuid>.json` fills
`DialogData`, `QuestData` and `FactionData`, each only if the player has no such attachment yet (see Task 10 below), the file left as is,
active quests whose quest is missing kept but ignored; (10) categories are folder names, read in sorted order
(case-insensitive, then natural), the first of two equal ids wins and the loser is logged; (11) the commands above
(`list` is new; `quest finish` gives no rewards and records the time; `quest start` forces the start and errors on a
quest that is not set up; `objective` keeps the 1.12.2 limits and then checks completion; `dialog show` is not ported);
(12) player messages translatable, command replies literal English; (13) not ported: opening dialogs and options,
availability checks, `dialog_gui_settings.dat`, quest log, completion and reward screens, NPC turn-in, compass and
minimap points, toasts, packets, money and mail, the waypoint block, scripting events and API, the default Villager
dialogs and Village quest (loading creates no folder), the `dialog.dat`/`quests.dat` migration, offline players, and
the rest of `playerdata/` (banks, mail, transport, item giver, compass, game data), and the 1.12.2 fallback
`playerdata/<uuid>.dat` (read when neither `<uuid>/<name>.json` nor `<uuid>.json` exists, 1.12.2 `PlayerData`).
Item paths upgraded (confirmed in the 1.12.2 save code): dialog `NpcMiscInv[]`, `DialogMail.MailItems[]`,
`Options[].Option.Dialogs[].NpcMiscInv[]`; quest `Tasks[].Item` (on failure only the item goes, so the objective is not
set up), `Rewards[].Item` (on failure the whole drop), `Rewards[].Availability.NpcMiscInv[]`, the older
`Rewards{NpcMiscInv[]}` and `Items{NpcMiscInv[]}`, `QuestMail.MailItems[]`; player `QuestData.ActiveQuests[].ExtraData.
Crafts[].Item`. `AvailabilityMiscInv` holds no items; `CompleterNpc` entity data is not upgraded (stage 3/4 reads it).
Fixed 1.12.2 bugs: duplicate ids across categories kept whichever folder the file system listed first (now sorted,
first wins, loser logged); `saveQuest` logged "Error rename" when the rename succeeded; `quest start` replied "started"
when the quest was not set up or the start was refused (now an error); `quest objective <value>` and `dialog read` did
not check completion (now they do); kill progress used 1.12.2 entity name keys that 1.21.11 lacks (now the display name).
Controller rulings (execution): fixture ids are 9001+ so test-created ids (`max + 1`) never collide; tests that reload
the server registries run in their own environment `customnpcs:story_reload`, and the command-block test in
`customnpcs:no_command_blocks`; the exit test installs the fixture into the server roots under its own categories and
reloads (private registries cannot drive the kill hook); each import test uses a fresh random-UUID player with the
fixture file copied to `<private root>/playerdata/<uuid>/`; quest commands run from a server source at the player with
the player as entity, output suppressed, with the 1.12.2 `@dp` (player name) and `@npc` ("QuestCompletion")
substitutions, and are refused with the 1.12.2 log line when the `command_blocks_work` game rule is off; `quest.completed`
is sent only for `Npc` quests (an `Instant` quest gets `quest.finished` from its turn-in); `Step` 1 orders progress
events only, not completion or `quest objective`; an `AREAKILL` bystander also counts their own `KILL` objectives, and
only when the killer has a matching `AREAKILL`; `ShowProgressInChat` (default true) gates the kill and craft lines;
`startedAt` is set on start (wall clock, as 1.12.2); `objective` range errors keep the 1.12.2 texts; CRAFT `LeaveItem`
(1.12.2 shrank the crafted stack a tick later) is not ported; symlinked category folders are not checked beyond the
lexical root check. Task 10: ruling 9 is read as "the first login where a 1.12.2 file exists, never twice": the
`legacy_import` attachment records the import, and with no file nothing is recorded, so a `playerdata/` folder copied
in after the players already played still imports at their next login; each section (`DialogData`, `QuestData` or the
top-level `ActiveQuests`/`CompletedQuests`, `FactionData`) is filled only when the file has its key and the player's
attachment is absent or holds no data (attachments that the item poll, a kill, a faction check or a command created
empty do not block it, while read dialogs, quests or faction entries the player already has are kept); a
`<uuid>/` folder file wins over an older `<uuid>.json`; a player file with an int `DataVersion` is not upgraded.
Review fixes (2d-3): (T1) `CloneStore.file` regained its empty-name guard; (T4) failed deletes and moves are logged and
reported instead of reported as done, and a category folder that cannot be listed is logged and skipped instead of
failing the server start; (T6) the turn-in reentrancy guard is tested (`self_chained_item_quest_turns_in_once`), plus
`@dp`/`@npc`, the command-block refusal, `startedAt` and suppressed command output; (T7) `ShowProgressInChat` honoured,
`area_kill_counts_once_per_player` pins one count per objective, the once-a-second poll gate is tested
(`item_poll_waits_for_its_tick`); (T8) the dialog list and reload tests assert no registry-wide counts; (T10) the
import is recorded by `legacy_import` instead of inferred from absent attachments, which every `getData` path created
(`import_fills_attachments_created_empty`), and the login test removes the shared `playerdata/` folder it leaves empty.
Final-review fixes (2d-3): (F1) the player poll also checks every active quest every 200 ticks, as 1.12.2 did, so an
`Instant` quest left complete (counts set by an import, a reload, a turn-in nested in another quest's command that the
reentrancy guard drops, a turn-in deferred by F3) is turned in; an `Npc` quest is still told completed once
(`recheck_turns_in_stranded_instant_quests`; restricting the poll to item/dialog quests again fails it and
`dead_player_turn_in_waits_for_respawn`); (F2) the login import catches any error past the file read (crafted-item
upgrade, decoding), logs it once with the player and file and records no `legacy_import`, so the next login retries
(no portable input makes the DataFixer or the codecs throw, so it is untested); (F3) a turn-in waits while the player
is dead or dying, the quest staying completed until the recheck after the respawn
(`dead_player_turn_in_waits_for_respawn`); (F4) the import log names the sections imported and those kept because the
player already held data; (F5) the empty `NpcStoryGameTests.LONG` register is removed.
Exit tests: `legacy_items_upgraded_and_logged` and `legacy_cross_references_intact` (the fixture loads with items
upgraded and references intact), `instant_kill_quest_turns_in`, `craft_counts_toward_quest`,
`item_poll_completes_item_quest`, and `exit_legacy_world_quest_completes` (fixture quests and dialogs reloaded into the
server registries, the 1.12.2 player imported with quest 9001 at 1 of 2 zombies; one kill finishes it with bread, a
poppy and 10 XP and starts quest 9002, an `Npc` quest that stays completed and keeps the 3 oak logs). Mutation checks:
`LegacyItems.fix` returning empty fails `legacy_fixture_loads_into_npc` and two more; skipping `Tasks[].Item`, a wrong
quest root, creating a folder on load and no `DataVersion` stamp are each caught; turning in `Npc` quests fails
`npc_quest_stays_completed` and `step_rules`; dropping the `AREAKILL` "not the killer" check or counting per objective
fails `area_kill_counts_once_per_player`; disabling the `Step` 1 gate fails `step_one_orders_kill_progress`; removing the
poll gate fails `item_poll_waits_for_its_tick`; not upgrading `Rewards[].Item` fails `exit_legacy_world_quest_completes`
(the bread reward alone did not: a 1.12.2 `Count`/`Damage` bread still decodes, so the fixture's quest 9001 also gives a
1.12.2 `red_flower`); dropping the import's section guards fails `import_runs_once` and
`import_skips_existing_faction_points`, gating sections on attachment absence again fails
`import_fills_attachments_created_empty`, ignoring `legacy_import` fails `import_runs_once` (stopped quests came back),
and skipping the `Crafts` upgrade fails `import_fills_attachments`.
Deferred minors from 2d-3: (T1) `CloneStore.list` sorts twice without a comment; `NpcFilesTest` lacks missing-parent
and excluding-filter cases; root checks are lexical only (symlinks), as before; the full gate was not re-run on the T1
fix commit; `..` is not asserted at `CloneStore.file` level (`validName` rejects it first). (T2) malformed
`Options`/`Dialogs` entries (non-compound, duplicate `OptionSlot`) are dropped on save; `save()` writes default title,
text, quest and command when absent (1.12.2 `saveToPartial`); no test for both `Dialog` and `Dialogs` present; no
mutation on `unknown_keys_survive_save`. (T3) a faction entry without `Points` loads 100 (1.12.2: 0); a stale
`TargetPart`/`TargetTitle` stays when the target name is emptied; `DimensionID` is read with `contains()` and no type
check; the save round-trip test lacks removal cases; old `Type` 1 entries read `Slot`/`Integer` (1.12.2) with a `Value`
fallback; a missing `NextQuestId` reads 0 (1.12.2). (T4) `categoryDir` re-lists the root per call; `StoryUpgrader`
copies `LegacyItems.isEmptyStack`; `DialogRegistry`/`QuestRegistry` repeat their static `get`/`unload` holders;
`registry_loads_on_server_start` cannot tell an eager from a lazy load; no tests for `deleteCategory`, cross-category
moves, `nextId` counting malformed files or an invalid category on save; fixture `Files.copy` without
`REPLACE_EXISTING`; an empty `<world>/customnpcs-gt/` is left after a run; a rollback delete that fails after a failed
move is only logged; the permission tests skip on non-POSIX systems or as root; a listing failure mid-iteration is
untested. (T5) `entryOrNew` overwrites a non-list `ExtraData` key; one `Targets`/`Crafts`/`Locations` entry per
`ObjectPos` (1.12.2 objectives have one target each); the dense `INT_STREAM` codec for `OptionRead`; `active()` returns
the live map; "a finished quest that is also active is dropped" is untested; its RED was a compile failure. (T6)
`DIALOG` `setProgress` lacks the unchanged early return; missing tests for `setProgress` range and `ITEM` errors, an
inactive quest, faction decrease, negative and hidden factions, the `RLDAILY`/`RLWEEKLY` finish millis and the chat
messages; `logSkippedRewards` copies the quest through `save()`; import order in `NpcStoryGameTests`; the `Step` 1 half
of `step_rules` is weak (T7 owns ordering); the 1.12.2 op notification on a refused quest command is not ported (log
only); the fix-round code came before its tests (red by mutation). (T7) `ShowProgressInWindow` and the achievement
packets wait for stages 3/4 (key kept); display-name matching and `TargetPart` are not isolated by tests; `earlierDone`
is computed for every objective even when `Step` is not 1; a `CRAFT` objective's item is decoded per craft event; the
`craft.0` partial path and its clamp are untested; the poll test sets `tickCount` on an unticked mock player. (T8)
`dialog unread` does not re-check quests (1.12.2). (T9) `CmdQuest` reads `quest_data` directly instead of a
`PlayerQuests` helper; the max-1 range message and setting a `DIALOG` objective by command are untested; `( 0<>-1)` is
shown for a quest with no objectives (unreachable). (T10) a corrupt player file logs an ERROR at every login (no
`legacy_import` is set); the newest-modified pick is fragile after copies (the current name as tie-breaker would be
better); the partial-decode branch, the int-`DataVersion` branch, a corrupt file and a file without `FactionData` are
untested; `FactionChecks.points` stores a faction's default points (1.12.2 `get`), so a player who met a faction NPC
before the file appeared has faction entries and keeps them instead of the file's. Tests: JUnit 150 → 197, GameTests
343 → 393 (391 before the final-review fixes). Known flakes seen while building 2d-3 (green on re-run): `day_shelter_seeker_finds_shade`,
`exit_kill_loot_xp_respawn`, `wanderer_outside_range_walks_home` (a mutation run) and
`pausing_wanderer_starts_at_1122_pace`.
**2d-4 ✅ (plan `docs/superpowers/plans/2026-12-12-stage-2d4-transport-bank-mail.md`, design
`docs/superpowers/specs/2026-12-12-stage-2d4-transport-bank-mail-design.md`):** money, transport, banks and mail,
server half. `noppes.npcs.money` (`PlayerMoney`, the `player_money` attachment under `GameData {Money, Donat}`;
`CmdMoney`, the top-level `/moneynpc get|set|add|pay`), `noppes.npcs.transport` (`TransportLocation`,
`TransportCategory`, `TransportRegistry` (SavedData `customnpcs_transport`), `PlayerTransportData` (`transport_data`),
`Transports` for unlocking and travel), `noppes.npcs.bank` (`CellSettings`, `Bank`, `BankContents`, `BankRegistry`
(SavedData `customnpcs_banks`, public contents under `PublicData`), `PlayerBankData` (`bank_data`), `Banks` for the
open, upgrade and access rules), `noppes.npcs.mail` (`PlayerMail`, `PlayerMailData` (`mail_data`), `MailOutbox`
(SavedData `customnpcs_mail_outbox`), `Mails` for sending, arrival, reading, money, ransom, return, delete, quest and
dialog mail, login delivery and the 200-tick check); `util.LegacyWorldImport` (the world `transport.dat`, `bank.dat`
and `banks/<id>.dat` on `ServerStartingEvent`), `NpcFiles.readLegacyDat` (gzip NBT, `*.dat_old` fallback, never
written), `LegacyItems.fixInventory`; `quest.LegacyPlayerImport` gains the `money`, `transport`, `mail` and `banks`
sections and `legacy_import` becomes `LegacyImportRecord {LegacyImport, LegacyImportSections}`; `PlayerQuests` pays
`RewardMoney`, `RewardDonat` and `QuestMail`. Commands: `/noppes transport list [<category>] | unlock|lock|travel
<players> <location>`, `/noppes bank list`, `/noppes mail list <player> | send <players> <subject> <text>` (gamemaster,
literal replies, `HELP` entries); `/moneynpc` level 0 for one's own `get` and `pay`, gamemaster for the rest,
translatable replies (14 `command.money.*` keys). All SavedData live on the overworld; all four attachments copy on
death and use the 1.12.2 keys; no new NBT keys on the NPC.
User rulings (2026-12-12, all twelve approved): (1) money is in this slice, both balances `0..Integer.MAX_VALUE`,
out-of-range payments refused, never clamped; (2) transport and bank definitions and public bank contents are
overworld SavedData, per-player state is attachments, mail to an offline player waits in the outbox until login;
(3) the world files import once at server start, only into registries holding just the defaults, recorded by
`Imported1122`; a registry with admin data logs one warning per start and is not merged; (4) the player import extends
`LegacyPlayerImport` with the sections `money, transport, mail, banks` (a 2d-3 record without a list reads as
`dialogs, quests, factions`), `banks` covering `playerdata/<uuid>/banks/*.dat` and the original `BankData` list even
without a `.json`; (5) lossless models: locations, banks, cell settings, bank contents and mail keep their whole
compound; (6) transport `Type` 1 always open, 0 and 2 need an unlock, travel costs `Cost` coins and `CostInv` items
(matched by item only) outside creative, dimensions -1/0/1 only, a missing level charges nothing; (7) banks keep the
1.12.2 access, open and upgrade rules with the upgrade cost ×n, no stored item is ever deleted by a rule or a
settings change, new bank ids are `max + 1`; (8) `TimeWillCome` is a delay (imported values converted), arrival and
30-day expiry checked every 200 ticks, reading marks read before its quest starts, items only after the ransom is
paid; (9) quest rewards pay `RewardMoney`, `RewardDonat` and a valid `QuestMail` at turn-in, `DialogMail` waits for
stage 3/4's dialog opening (`Mails.sendDialogMail`); (10) the commands above; (11) mail timings (120–300 s delay,
30 days, 200 ticks), the 5 % coin commission (min 1) and the `€`/`₱` symbols are constants until a config slice;
(12) not ported: screens, containers, packets, the mail sending cost, the transporter/banker/postman roles, the
mailbox block, client notifications, scripting events, auction and market, bank name fix-up against known players,
offline players in commands, the 2d-3 T2 dialog minor and the `factions.dat` import.
Controller rulings (execution): (P1) the server-start import test runs in `customnpcs:economy_import` and the exit
test in its own `customnpcs:economy_exit`, so no two tests replace the server registries or write
`<world>/customnpcs/` at once; (P2) travel tests store dimension 0, the GameTest level being the overworld; (P3) the
outbox is delivered at login only after the legacy import (`Mails.onLogin` at `EventPriority.LOW`), so delivered mail
never blocks the file's mail; (P4) every 2d-3 use of `legacy_import` moved to `LegacyImportRecord`; (P5) import and
exit tests use a fresh random-UUID survival player with the fixture copied under that UUID; the exit test deletes only
its own UUID folder and restores the registries. (T3) `lastID` is raised
to the largest loaded id and a duplicate `CategoryId` is skipped, since 1.12.2 files can carry a lagging `lastID`.
(T6) the SavedData key `LastBankId` keeps bank ids at `max + 1` after a bank with no public contents is removed.
(T8) a cell whose clamped start is 0 is refused with `NO_SUCH_CELL` before any cost (1.12.2 charged it on every
open). (T9) the plan's `delayFromLegacy(1000, 150000)` example contradicted its rule, and the rule won; `returnToSender`
does no name-cache or network lookup: `SenderUUID` set → that player (online → mailbox, known player file → outbox,
unknown → deleted with `mailbox.error.return.player`); no `SenderUUID` → an online player of that name (ignoring
case), else the mail is kept with the new `mailbox.error.return.offline`; it returns `ReturnResult`. (T10) additive
player sections merge instead of being skipped when the player already holds data (mail added with unique ids, the
union of unlocked locations, banks filled per bank id the player holds no contents for), money keeps the 2d-3 section
rule; imported mail arrives at import time (delay raised to `importMillis − received`), so the 30-day expiry counts
from the import instead of deleting every old letter and its items at the first check; an unreadable bank file leaves
only `banks` unrecorded (retried next login) while the other sections apply; each section is recorded right after it
is applied. (T11) a creative player's `/moneynpc pay` credits the recipient without charging the payer (1.12.2).
Resolved by the controller: 1.12.2 never paid donat, so coins then donat is the plan's order; 1.12.2's item-quest
re-check after travel takes cost items is covered by the 2d-3 item poll and the 200-tick re-check; the cell id is the
list index (1.12.2 load and save used it).
Item paths upgraded (confirmed in the 1.12.2 save code): transport `NPCTransportCategories[].CategoryLocations[].
CostInv.NpcMiscInv[]`; bank `Data[].BankCells[]` (or `BankCeils[]`) `.CeilCurrency` and `.CeilUpgrade`, original form
`BankCurrency.NpcMiscInv[]` and `BankUpgrade.NpcMiscInv[]`; public `banks/<id>.dat` and player
`playerdata/<uuid>/banks/<id>.dat` `cells[]` (or `ceils[]`) `.NpcMiscInv[]` (`BankData.getNBT`); player
`MailData[].MailItems[]` (`PlayerMail.save`) and the original `BankData[].BankInv[].BankItems.NpcMiscInv[]`
(`PlayerBankData.load`, `PlayerDataController`). A dropped item is logged once with its file and path.
Fixed 1.12.2 bugs: mail never arrived for survival players (`TimeWillCome` stored absolute, read as a delay; now a
delay, imported values converted); the original-form player bank migration was unreachable and the old-file move
dropped `BankData` (now imported); a cell upgrade took the upgrade items only when the cell had an opening item and
checked `CeilUpgradeDonat` once but charged it ×n (both ×n now); settings changes and bank removal deleted bank items
and removed bank ids were reused (nothing deleted, ids `max + 1`); `/moneynpc get donat` showed coins, donations
clamped to `Long.MAX_VALUE` on `add`, `pay` lost the difference when the recipient was capped (refused now);
`TransportLocation.copy` copied yaw into pitch; `transporter.hover.not.money|not.item` had broken colour codes; a
`StartCeil` 0 cell charged on every open; `pay` of 0 cost 1 coin (now 1..MAX). The player lands at the centre of the
location's block (1.12.2 passed the raw integers).
Review fixes (2d-4): (T2) `readLegacyDat` logs an unreadable file instead of returning empty silently; (T3) `lastID`
raised to the largest loaded id, duplicate category ids skipped, mutations recorded; (T5) travel teleports first and
charges only after a non-null teleport (`TravelResult.BLOCKED`, `travel_blocked_takes_nothing`); (T8) the previous
cell counts as full when its slots reach its max (≥, so slots above a lowered max no longer block the next cell
forever) and a zero-start cell is refused before any cost; (T9) `returnToSender` without name-cache lookups, the
`ReturnResult` enum, UUID-less mail to an offline sender kept; (T10) imported mail arrives at import
(`imported_old_mail_survives_expiry_check`), an unreadable bank file retries only `banks`
(`unreadable_bank_file_retries_only_banks`), sections recorded as applied.
Final-review fixes (2d-4): (F1) outbox mail arrives at its delivery at the latest (delay raised to the time it
waited, as the import does), so the 30-day deletion counts from the login instead of deleting old outbox mail and its
money and items at the first check (`old_outbox_mail_survives_check_after_login`); (F2) a `BankData` list cell whose
number a bank file's cell holding items took is kept, locked, under the highest cell number + 1 with its item count
logged, instead of dropped (`bank_list_cell_clash_keeps_both`); (M1) id-less transport locations are numbered after
every stored id, so none is dropped, and a duplicate location id is logged; (M2) `takeMoney` never credits a negative
`Money` or `Donat`; (M3) `util.CostItems` counts and takes transport and bank cost items from the 36 main slots only
(travel took armour and offhand before), replacing both copies of the loops; (M4) `LegacyWorldImport.run` catches and
logs each import's failure on its own; (M5) an undecodable transport or bank cost item is logged once, naming the
location or bank and the item id. Both Important fixes were seen failing first.
Exit test `exit_legacy_world_economy` (`customnpcs:economy_exit`): the fixture `transport.dat`, `bank.dat`,
`banks/9001.dat` and a player folder in the server's `<world>/customnpcs/`, fresh server registries,
`LegacyWorldImport.run`, then a login: 120 coins imported; `/noppes transport travel @a[tag=…] GtPort` (type 1, 5 coins
and 2 1.12.2 `minecraft:log`) lands at 2 1 2 and leaves 115 coins and no oak logs; bank 9001's public contents hold 3
oak logs in slot 4; `/noppes mail list` shows the imported letter unread (it arrived at the import); a quest with
`RewardMoney` 10 and a `QuestMail` turned in leaves 125 coins and a second letter.
Mutation checks: not upgrading `CostInv` fails `transport_dat_imports_with_items_upgraded` and
`exit_legacy_world_economy` (the logs stay); skipping the
public bank read fails `bank_dat_imports_with_items_upgraded`; (T3) dropping the old-category removal, the load-time and
save-time `lastId` raises, the last-category guard and the `Imported1122` write each fail a `TransportRegistryTest`;
(T5) debiting before `NO_LEVEL`, no `LOCKED` check, charging creative players, ignoring yaw/pitch and taking items
before the money check each fail a travel test; (T8) the 1.12.2 upgrade-item bug fails both upgrade tests; (T9)
dropping the "already read" check fails `read_starts_quest_once`, dropping `MailQuestTitle` on save fails
`loads_1122_mail`, an outbox `take` that keeps its entry fails `outbox_delivers_once_at_login` and
`expired_mail_removed_on_check`, `takeMoney` checking only coins fails `take_money_twice_pays_once`, the `returned`
refusal and the case-insensitive name match each fail their return test; (T10) a missing section list decoding as
empty fails `import_after_2d3_adds_new_sections_once`, and no `delayFromLegacy` fails
`import_fills_economy_attachments`. (T1's "not paying quest money fails `quest_pays_money_and_donat`" was its RED run,
not a mutation.)
Deferred minors from 2d-4: (T1) a stale "Money, donat and mail rewards come with 2d-4" javadoc above `payMoney`; the
refused-credit path is untested; `PlayerMoney`'s decoder clamps silently; `PlayerMoneyTest` style; the reward reentrancy relies on the 2d-3 turn-in
guard test. (T2) `fixInventory` edge cases (missing list, air slot, `Slot` kept) untested; import order and
fully-qualified names in tests; `installDat` was first exercised in Task 4. (T3)
location setters bypass `setDirty` and the name check (re-save through `saveLocation`); `category.locations()` is the
live map; an unchanged save renames a pre-existing duplicate name; `npc()` is not type-checked; `saveLocation` throws on
an unknown category; the duplicate-category warning does not name its dropped locations; an `assertSame` helper and
summary-only mutation evidence. (T4) no assertion that `lastID` carries over. (T5) no "short of both → `NO_MONEY` first" assert; `BlockPosCentre` is needless; creative travel
lacks teleport and item asserts; the cost re-check is not atomic with handlers that change coins or items during the
teleport; `BLOCKED` sends the player no message; a needless entries list in `neededItems` (gone with
`CostItems`). (T6) banks are built only through `Bank.load`; `publicContents()` is
live and edits do not `setDirty`; a bank with no `BankID` can take a later bank's id; `startSlots()` is not clamped in
`CellSettings`; an empty registry gets bank 0 back on reload; duplicate cell entries are not merged (unreachable, not
lost). (T7) a third copy of the empty-stack test; untested: a public file for an id not in `bank.dat`, a dropped item
in a public file, the `BankCeils`/`ceils` spellings, `bank.dat_old`, a refusal leaving public files alone; public files
are read for non-public banks too; a dropped original-form upgrade item changes the cell max to 27. (T8) bank cost items
match by item only (as ruling 6); `bank.hover.changed.false` is not red; creative open/upgrade untested; an open cell whose
`StartCeil` is later set to 0 reports `NO_SUCH_CELL`; upgrade refusals report only the first shortfall;
`shrunk_settings_keep_items` uses an unregistered bank and fully-qualified names. (T9) creative
arrival is not persisted (1.12.2 zeroed `TimeWillCome`); a UUID-less return matches any online player of that name;
the `returnToSender` javadoc's refusal list relies on `takeMoney`/`payRansom` setting `Returned`; `LangTest` style.
(T10) the merge paths (existing bank kept, transport union, unknown bank id, `UnlockedSlots` fallback, locked cell
with items) are untested; a stray
bank file warning and a failed bank read each log twice; no test forces a throw mid-apply; a player with only an
unreadable bank file retries every login; the section names are repeated in 3 places; `LegacyPlayerImport` is 511
lines. (T11) no `<Admin: name>` suffix on set/add notifications; `transport lock|unlock` replies even when nothing
changed; `kind.add/set` results are ignored after the pre-check; no test for creative pay or a level-0 `get` of
another player's donations. (Final review) outbox mail is delivered twice if the server crashes between
a login and the next autosave (the outbox is saved emptied, the player file is not); `/moneynpc pay` gives the payer no
success reply (1.12.2 neither); the Review Focus 4 tests use garbage bytes, not a truncated gzip, there is no mail
without `MailItems`, and the unreadable-file fallback logs two warnings.
Follow-ups: mail outbox entries never expire; a config slice for currencies, mail timings and the commission;
transport locations store 1.12.2 int dimensions, so modded levels need a dimension key.
Tests: JUnit 197 → 235, GameTests 393 → 454 (452 before the final-review fixes; three final gate runs after them: JUnit 235/0 each, GameTests 454/454 twice, and once 453/454 with `no_burn_under_roof`
failing at tick 2, untouched by 2d-4 and green on the re-run). Known flakes seen while building 2d-4 (green on re-run):
`wanderer_outside_range_walks_home` (a mutation run), `day_shelter_seeker_finds_shade` (a mutation run) and
`no_burn_under_roof` (new, final gate run 3).
**2d-5 ✅ (plan `docs/superpowers/plans/2026-12-13-stage-2d5-items-blocks.md`, design
`docs/superpowers/specs/2026-12-13-stage-2d5-items-blocks-design.md`):** items and blocks that need no screen.
`noppes.npcs.availability.Availability` (a lossless evaluator with the 1.12.2 keys and old forms: day time, dialogs,
quests, factions, scoreboard, player names, level, money, items, health, regions as "outside every region", stored data
as an empty store), the blocks `npcwaypoint` (`TileWaypoint`: every 10 ticks players in the range box whose name
matches mark the quest objective, chat line only with `ShowProgressInChat`), `npcborder` (`TileBorder`: the 1.12.2
push, action-bar message, pearls discarded with their thrower, adjacent settings copied on placement),
`npcredstoneblock` (`TileRedstoneBlock`: on/off ranges, 15 strong and weak power, off while NPCs are frozen), and the
placeholders `npcmailbox` (types 0..2) and `npccarpentybench` (rotation only); the items soulstone (empty and filled,
`soulstone` component), cloner (`cloner_settings`), pather (`pather_target`: NPC UUID plus level key), teleporter
(swing jump), and mounter and scripter registered without behaviour; `LegacyItems.fix` converts the 1.12.2 item tags on
every import path and `LegacyEntityData` upgrades a stone's or cloner's stored entity only when released or summoned.
The 1.12.2 ids stay (`npcwaypoint`, `npcborder`, `npcredstoneblock`, `npcmailbox`, `npccarpentybench`, `npcwand`,
`npcmobcloner`, ...). No new commands: block settings are `/data merge block` on the 1.12.2 keys, item state is `/give`
components.
User rulings (2026-12-13, all fourteen approved): (1) scope: waypoint, border, redstone, soulstones, pather clicks,
cloner sneak-summon, teleporter swing, `Availability`, the three components and the legacy item upgrade; mailbox,
bench, mounter and scripter registered without behaviour; every screen, packet, the mounter's mounting, recipes and
roles out; (2) the 1.12.2 ids kept for all twelve; (3) mailbox and bench as plain placeable blocks, so imported stacks
survive; (4) one data component per item, synced, the pather storing UUID and level key; (5) item tags converted in
`LegacyItems.fix`, entity data upgraded at release or summon (`DataVersion` 1343), an unconvertible tag stays in
`custom_data` and is logged; (6) `Availability` ported now, not wired into dialogs or quest drops, three 1.12.2 load
bugs fixed; (7) waypoint rules above; (8) border rules above, the block state's `rotation` the source of truth; (9)
redstone block rules above, availability keys at the root of the block entity compound; (10) soulstones usable by
anyone, animals yes and NPCs no (constants), stored without passengers, a new UUID per release, the stone used only
after a successful spawn; (11) tools gamemaster-only, the cloner keeps its settings on a failed summon, the teleporter
never breaks blocks, wand, cloner, mounter and scripter claim NPC clicks; (12) no new commands; (13) of the 2d-4
minors only the stale `payMoney` javadoc is taken; (14) progress card server core 55% → 60%, overall ~19% → ~21%.
Controller rulings (execution): (P1) tasks 6 and 8 release or summon only current data, and Task 9 added the legacy
upgrade to `ItemSoulstoneFilled.release` and `ItemNpcCloner.summon`; (P2) redstone, border and waypoint GameTests that
depend on which players are near gate the block on their own player's name (or unique waypoint names), since parallel
tests share one level; (R1) the block entities are `blocks/tiles/{TileWaypoint,TileBorder,TileRedstoneBlock}`, the
1.12.2 names; (R2) the old `AvailabilityDayTime` int follows the 1.12.2 enum order (1 = Night [18,6], 2 = Day [6,18]);
(R3) day-time GameTests use the noon and midnight environments, the hour-7 case in JUnit; (R4) the money condition's
kind is read from `Type` (the key 1.12.2 saved), the comparison from `EqualsType`; (R5) `AvailabilityRegions[{ID,
Availability}]` is a new key (1.12.2 never saved regions), InSide fails and OutSide passes until regions exist; (R6) the
frozen redstone test has its own `frozen_redstone` environment, since sharing `frozen` broke
`freeze_stops_ai_and_damage`; (R7) a border never pushes spectators (1.12.2 did); (R8) missing border keys load as the
spec defaults (height 10, `availability.areaNotAvailable`); (R9) tool clicks (wand, cloner, mounter, scripter, pather)
are claimed client-side even while the NPC is attacking (1.12.2 returned `!isAttacking()` for every click); (R10) the
teleporter's `use` and `useOn` return `CONSUME` so a right-click does not swing (a swing is a jump); its dimension list
is stage 4; (R11) an empty soulstone refuses a tamed animal (an `OwnableEntity` with an owner) unless the player is its
owner or a creative gamemaster, with `availability.permission` (1.12.2 let anyone take it); (R12) the border keeps
resistance 10 as spec goal 1 and 1.12.2 had it, so TNT can remove it, and changing that is a user call (follow-up for
the user: bedrock-like resistance); (R13) the final-review fix wave takes I1-I3, M1, M2, M5-M7, T9(1) and T9(3), and
defers M4, M8, M9 (beyond I1's pre-assert) and the per-task minors.
Fixed 1.12.2 bugs: the pather crashed on an NPC with an empty path (`list.get(list.size() - 1)` before the empty
check); a soulstone stored its entity's riders and left them in the world, so releasing duplicated them; a failed
cloner summon deleted the cloner's settings and an embedded clone with them; `Availability.load` read every player
name's type from the root `Availability` key (every `Except` loaded as `Only`), loaded the old quest keys
(`AvailabilityQuestId`...) into the dialog conditions and let an out-of-range faction type change the stance; the
money condition's kind was read from `EqualsType` instead of `Type` (R4, found by the controller); a creative player's
filled soulstone released entities with the same UUID each time (a new UUID per release now).
Where the DataFixer leaves a 1.12.2 mod item (Task 9): the item `tag` moves verbatim to
`components."minecraft:custom_data"` (every key, nested compounds untouched, e.g. `.Entity`, `.Settings.Name`,
`.NPCUUIDMost`), and `Damage` is kept nowhere (a mailbox `Damage:2s` fixes to `{count:1,id:"customnpcs:npcmailbox"}`),
so `LegacyItems.fix` reads the raw `Damage` before running the fixer; `Count` becomes the int `count`.
`upgradeTags` then moves the soulstone, cloner and pather keys into their components (validated with the component's
own codec first) and the mailbox `Damage` 1..2 into `block_state {type}`.
Review fixes (2d-5): (T6) the client claims the soulstone's entity click (`EntityInteract` was cancelled on the server
only, so the empty stone still ran the vanilla villager trade or animal feeding on the client); (T7) the pather's
missing-NPC and permission guards were mutation-checked (removing the `npc == null` return fails
`pather_with_missing_npc_does_nothing`, skipping `isGamemaster` fails `pather_needs_gamemaster`; no code change);
(T9) a malformed pather tag (no UUID pair, which every real 1.12.2 pather carries from `ItemNpcMovingPath.register`) is
kept in `custom_data` with a note instead of silently deleted (`pather_without_uuid_keeps_tag_and_notes`); the
implementer's claim that real pathers have no UUID was wrong and withdrawn; (T4) the day-time test drift fix:
`availability_daytime_by_day` asserted hour 12 at noon but the batch clock can reach 13, so the exact-hour asserts
became 11..13 and 23..1 (window asserts kept).
Mutation checks: (T2) reading the player-name type from the root key fails two `AvailabilityTest`s; (T3) stopping at
step 1 fails two waypoint tests; (T4) the hysteresis and the availability gate fail their redstone tests; (T5) ignoring
creative fails `border_spares_creative`; (T6) switching to `getEncodeId` plus `saveWithoutId` makes
`store_twice_gives_one_stone` fail the removed/dead check; (T7) first-versus-last point fails `pather_appends_points`,
and the two guards above; (T8) seven mutations, six of them guards, each caught; (T9) skipping the entity upgrade at
release fails `legacy_npc_soulstone_releases_upgraded_npc` and `legacy_soulstone_becomes_component`, mailbox `Damage`
handling off fails `legacy_mailbox_type_and_bench_kept`, a pather `NPCDIM` -1 read as overworld fails
`legacy_cloner_and_pather_convert`, and `isCurrent` `>=` to `==` fails the JUnit
`LegacyEntityDataTest.currentAndLaterVersionsAreCurrent` (the GameTest of the same case does not catch it); (T10)
`isAvailable` returning `true` fails the exit test and five border tests.
Exit test `exit_waypoint_border_story` (Task 10, in the `story_reload` environment since it loads a 1.12.2 quest file
into the shared registry; fixture `story/quests/Exit Town/9101.json`, a LOCATION quest on `GtExitTown`): a survival
player with the quest started is turned back by a border gated on quest 9101 (position and message asserted) while a
redstone block with the same availability stays off; standing in the waypoint's range finishes the quest; the player
then stays in the border's column unpushed, the redstone block turns on and its lamp lights; a legacy 1.12.2 pig
soulstone releases a pig.
Final-review fixes (2d-5): (I1) the redstone block updates the blocks around each neighbour on every state change,
placement and removal, so a lamp behind a solid block next to it lights and goes out (`redstone_powers_through_a_block`,
`redstone_removal_updates_blocks_behind`); (I2) a border dismounts a riding player before the push
(`border_dismounts_riding_player`); (I3) soulstones refuse another player's tamed animal (R11,
`store_refuses_someone_elses_pet`); (M1) `NeoForgeData` is the redstone block entity's own key, not a kept root key
(`redstone_neighbour_data_is_its_own_key`); (M2) a pearl whose owner is in another level is only discarded, the owner
is not moved (`border_pearl_of_owner_in_other_level_is_only_discarded`); (M5) `RightClickBlock` with the teleporter in
the main hand denies the block use on both sides (`teleporter_denies_block_use`, server branch); (M6) tool clicks drop
an NPC's target only for gamemasters, the click still claimed (`tool_click_drops_target_only_for_gamemaster`); (M7) a
legacy stone's `Name` key (`entity.Pig.name`) becomes the entity type's description id when the entity id resolves;
(T9 1) `LegacyEntityData` runs `LegacyCloneUpgrader` only for data version <= 1343, a newer-but-old NPC payload goes
through the DataFixer from its own version (JUnit); (T9 3) a filled stone whose `custom_data` has no `Entity` is noted
once (`legacy_stone_without_entity_is_noted`). Mutation: reducing the removal update to the block's own neighbours fails
`redstone_removal_updates_blocks_behind`. Deferred from the final review: (M3) explosions can remove the border
(R12, a user follow-up); (M4) a filled stone, cloner or pather inside a container item (shulker box, bundle) is not
converted or noted; (M8) type-0 mailbox stacks that differ by a `block_state` component; (M9) `redstone_on_near_off_away`
moves its player 25 blocks outside its structure.
Deferred minors from 2d-5: (T1) an unused AT constant in `NpcItemGameTests`; no `STREAM_CODEC` round-trip test;
rotation code duplicated in three blocks; the pather tooltip lines .3-.6 describe an unported sphere display;
`NpcItemRules` unused until tasks 6-9; placeholder mailbox and bench models. (T2) an undecodable stack condition is
silently empty and re-decoded per call; the faction read stores a default (1.12.2 and 2d-3 behaviour); the 10-cap
counts non-compound entries; the old-key loops are duplicated; test gaps for old keys 2-4, `MiscInv` flags, health
wrap and slots other than 0. (T3) try/finally boilerplate in waypoint tests; `findLocation("")` guard untested;
range floor and other-name not mutation-checked; import order; tests set data with `loadWithComponents`, not `/data
merge`. (T4) availability written back from the raw compound; the hysteresis test passes if never ticked;
`BlockActivated` only presence-asserted; the 20-tick cadence untested. (T5) a failing
player and their own pearl in one column give two pushes and two messages in a tick (as 1.12.2); rotations 1 and 3
untested; mutation evidence only for creative. (T6) the leash is
neither stripped nor dropped (untested); a silent `false` when `getEncodeId` is null; test gaps (full-inventory drop,
creative `useOn`, off-hand, refused-target claim). (T7) the pather is missing from the `tools_claim_npc_click` loop;
`setLastHurtMob(null)` unasserted; a double discard in a test. (T8) a fractional `groundOffset` is dropped (slabs, snow,
carpet and fences spawn one level high); a sneak-click with no settings shows the failure message (1.12.2 silent); no
permission message on a non-gamemaster right-click; the `teleportTo`-false branch untested. (T9) kept-stack notes are
logged by every caller under a "dropped" or "removed" prefix (misleading wording on all import paths); a filled stone with
no tag at all is not noted (it holds nothing); a mailbox `Damage` outside 0..2 becomes type 0 silently; the 3-arg `upgradeTags`
overload is unused; the fixture is re-parsed per call in tests. (T10) the player is untagged; the fixture `Text` is
copied from a kill quest; registration sits mid-list; inline fully-qualified names; a nested try/catch; only the border
mutation was checked. Import order in several test files. From the final review: the border keeps resistance 10 (spec goal 1, 1.12.2), so
TNT can remove it (user call, follow-up); 1.12.2 stacks inside container items (a shulker box in a bank) are not
converted or noted; type-0 mailboxes from the tab and from `/give` do not stack; the teleporter can still jump on the
client swing after an entity interaction (talking to an NPC); a pearl owner far away in the same level is still pulled
to the border; the creative-gamemaster soulstone pass on another player's pet is untested; test realism (a redstone
test moves its player outside its structure). Still open from 2d-4: the outbox crash-window duplicate (mail
delivered twice if the server crashes between a login and the next autosave) and outbox entries never expiring.
Follow-ups: the border regions (`BorderController`) and their commands; wiring `Availability` into dialogs, dialog
options and quest drops; crafting recipes (the 1.12.2 ones were carpentry "global" recipes); the editors, mailbox and
bench screens, mounter mounting and the scripter (stages 3/4 and 5); roles' soulstone rules.
Tests: JUnit 235 → 258, GameTests 454 → 532 (257 and 523 before the final-review fixes; three final gate runs after them: JUnit 258/0 each, GameTests 532/532
twice, and once 531/532 with `wanderer_outside_range_walks_home` failing on tick 402, untouched by 2d-5 and green in the
other two runs). Known
flakes seen while building 2d-5 (green on re-run): `pausing_wanderer_starts_at_1122_pace` (Task 4 gate),
`exit_kill_loot_xp_respawn` (Task 8), `wanderer_outside_range_walks_home` (final gate run 2) and `availability_daytime_by_day` (fixed, see above).
**2d-6 ✅ (plan `docs/superpowers/plans/2026-12-16-stage-2d6-npc-jobs.md`, design
`docs/superpowers/specs/2026-12-16-stage-2d6-npc-jobs-design.md`):** NPC jobs that need no screen, plus the two open
2d-4 mail bugs. `noppes.npcs.roles.JobType` (the 1.12.2 ids: 0 none, 1 bard, 2 healer, 3 guard, 4 item giver, 5
follower, 6 spawner, 7 conversation, 8 chunk loader, 9 puppet, 10 builder, 11 farmer), `JobInterface` (the 1.12.2
hooks) and `NpcJobGoal`; `NpcJob` on the NPC root selects the job and the job's keys live on the NPC root as in
1.12.2. A job is set with `/data merge entity` on the 1.12.2 keys (no new commands). `NpcLines.say` sends `<name>:
text` with `{player}`, `@p`, `@npc` and `&` handled, and plays the line's sound to that player. Ported jobs: `JobGuard`
(`GuardTargets`, the 1.12.2 entity name table in `LegacyEntityNames`, the old animal/mob/creeper flags through
`MobCategory`), `JobHealer` (`HealerData` and the old form), `JobFarmer` (scan, harvest, chest modes 0..2, held item
in the main hand), `JobFollower` with the reusable `NpcFollowGoal`, `JobChunkLoader` (3×3 ticking chunks through a
NeoForge `TicketController`, 48 blocks, 10 minutes), `JobConversation` (lines, availability, quest start),
`JobItemGiver` (five giving methods, the `item_giver_data` attachment, `global.dat` id counter, `itemgivers` player
import) and `JobSpawner` (both sets, clone and entity entries, helpers tracked by the spawner's UUID). The bard, puppet
and builder keep their 1.12.2 keys verbatim and do nothing (bard and puppet stage 4, builder stage 4/5). The mail
outbox now delivers exactly once (`OutboxId`, `OutboxReceived`, entries dropped after `PlayerEvent.SaveToFile`) and
entries expire after 90 days. The border block's resistance is now 3 600 000 (ruling 15), so TNT no longer removes it.
User rulings (2026-12-16, all sixteen approved): (1) scope: the job framework, guard, healer, farmer, follower job
(with `NpcFollowGoal`), chunk loader, conversation, item giver (player record, import section, `global.dat` counter),
spawner, NPC chat lines, the two 2d-4 mail bugs and the 2d-5 T9 note wording; bard, puppet and builder kept as data;
roles (2d-7), screens, packets, bubbles, NPC interact/killed/world lines and scripts out; (2) jobs set by `/data merge
entity` on the 1.12.2 keys, no new commands; (3) job keys on the NPC root, `NpcJob` the only selector, the root `Type`
key neither read nor written, the old job's keys dropped at the next save after a change; (4) bard, puppet and builder
keep their keys verbatim and do nothing until stage 4 (builder 4/5); (5) NPC lines are chat lines now (`<name>: text`,
the 1.12.2 substitutions, the sound to that player), the NPC's own interact lines not ported; (6) guard entries keep the
1.12.2 `entity.<Name>.name` strings and also accept entity type ids, the old animal/mob/creeper flags convert through
`MobCategory`; (7) healer `PotionID` stays the 1.12.2 vanilla id, applied once per `Speed` period; (8) farmer:
synchronous scan every 1200 ticks, the crop item the first loot drop that is not the seed, the first chest found,
`ReturnToStart` never written while harvesting, the held item in the vanilla main-hand slot only; (9) the follower job
walks to its named leader with `NpcFollowGoal`, the leader kept until removed, killed or beyond `NpcNavRange`; (10)
chunk loader: a NeoForge `TicketController` with entity-owned ticking tickets (3×3), 48 blocks and 10 minutes of wall
clock, tickets kept at world load and released when the NPC has not claimed them within 600 ticks, a future
`ChunkPlayerLastSeen` read as now; (11) conversation and item giver as 1.12.2 with the chained giver fixed, the id
assigned on the first server tick from `customnpcs_global`, `global.dat` and the player record imported with every
time counted from the import; (12) spawner as 1.12.2, helpers tracked by the spawner's UUID, the one-by-one
off-by-one and dead-only adoption fixed, entity entries upgraded at spawn through `LegacyEntityData`; (13) the mail
outbox delivered exactly once (`OutboxId`, `OutboxReceived`, entries dropped on `PlayerEvent.SaveToFile`) and expiring
90 days after sending; (14) of the 2d-5 deferred minors only T9 (the misleading "dropped"/"removed" prefix on
kept-stack notes) is taken; (15) YES: the border block becomes TNT-proof (resistance 3 600 000, plus
`border_survives_explosion`); (16) progress card server core 60% → 65%, overall ~21% → ~22%.
Controller rulings (execution): (P1) until its own task, every unported job id is a kept-keys placeholder, so no
1.12.2 job key is lost; (P2) the daily item-giver test sets the player's record to the previous day, since no command
or environment advances game time; (T1-a) loading the same `NpcJob` keeps the job instance and reloads its keys (a
`/data merge` must not restart a conversation or orphan spawner helpers); (T1-b) a job change calls the old job's
`delete()`; (T1-c) the root `Puppet` compound is kept only while `NpcJob` is 9; (T1-d) a line's sound plays even with
blank text; (T2-a) `GuardTargets` is written in the 1.12.2 `[{Line:"..."}]` form and read in both forms; (T2-b) the
healer treats an NPC of a hostile faction as an enemy without the `AttackOtherFactions` gate (1.12.2 had none); (T2-c)
the healer doses on a per-effect next-dose tick (the 1.12.2 `% speed < 3` missed with vanilla's every-other-tick goal
evaluation); (T2-d) `LegacyEntityNames` is the 1.12.2 `EntityList` name table checked against the vanilla
`EntityIdFix` map; (T3-a) a follower teleports when there is no path that reaches its leader (a walled leader always
yields a partial path); (T3-b) the first leader search runs at once; (T4-a, T4-b) missing conversation range, delay
and quest keys load as 0 (1.12.2 `getInteger`), the 20, 400 and -1 defaults apply to a fresh job only; (T5-a) a
chained giver skips empty slots, and an empty chain gives nothing, says nothing and records nothing; (T5-b) an
`AIDisabled` giver keeps id 0; (T5-c) `global.dat` is re-read every start, raising the counter is idempotent; (T5-d)
the `itemgivers` import fills only ids the player has no record for; (T6-a) `reset()` releases only the chunk tickets
the instance claimed; (T6-b) "never seen" is -1; (T6-c) the test seam `JobChunkLoader.watchOnly`; (T6-d) no
`ChuckLoaders` cap until the config slice; (T7-a) a stem's fruit is a non-air block without a block entity at the
stem's facing; (T7-b) a missing `JobChestMode` loads as 1; (T7-c) a reloaded farmer carrying an item rescans for a
chest once before dropping; (T7-d) the scan is a ±`Range` cube, server thread, once per 1200 ticks; (T7-e) after 400
ticks walking to the chest the farmer inserts from where it stands; (T8-a) each alive spawner turn starts the
cooldown (×0.9/1.1); (T8-b) `stop()` only adopts and checks helpers, the full reset stays on `reset()` and
`killed()`; (T8-c) the one-by-one cycle continues after the highest slot still out; (T8-d) missing spawner cooldown,
`DespawnInReset`, `IsExactOffsetSpawn` and `DespawnOnTargetLost` load as 0/false; (T8-e) `count` is not saved,
`SpawnMaximum` is read and written back; (T8-f) an entity entry without `DataVersion` is current data, only older
versions are upgraded; (T8-g) spawn data is built once per job instance and cached; (T8-h) an entry counts as present
when the set has any entry, validity is checked at spawn time; (T8-i) the corrected spawn position is centred in its
block; (T9-a) `OutboxId` is stripped from the mailbox copy and `add` always assigns a fresh id; (T9-b) expiry runs in
each player's 200-tick check; (T9-c) the five outbox GameTests share one `MailOutboxEnvironment`; (T10-a) the exit
test's mutation is `ONCE` → true instead of record-before-give (killed in Task 5).
Fixed 1.12.2 bugs: the guard's old `GuardAttack*` flags added nothing (reversed `isAssignableFrom`); the farmer never
found a first chest (so chest mode always dropped) and overwrote the saved `ReturnToStart` while harvesting; a chained
item giver never gave (index 0 skipped and never advanced), and an empty chain started the cooldown and said its line
(T5-a); the spawner's one-by-one type ran one past the last entry, `reset` adopted only dead entities so a reload
orphaned every living helper, helpers were tracked by session entity id, and a helper killed at once let the spawner
refill at once (T8-a); `HealerSettings.setTime` set the speed (API only, noted); the root `Type` key was written by
both role and job.
Review fixes (2d-6): (T4) the conversation mode test was vacuous, it now samples `isWorking` every tick; (T6) the
chunk loader's `serverStarted` cleared the inherited tickets after the validation callback had run, so they were
forgotten and never swept (it now only records the start tick, new GameTest `inherited_ticket_survives_server_start`);
(T7) the farmer's `MOVE` flag was nominal and the return-home test did not isolate `blocksReturnHome` (the goal now
runs continuously while plucking, the test is isolated, a replant-removal mutation kills `farmer_harvests_once`); (T8)
an alive turn was not gated on the aggro range and burned the cooldown, the legacy entity fixture read as current
data, and the cooldown test killed its mutation only about 2.5% of the time (aggro gate before the cooldown, fixture
with `HandItems`, an `isOnCooldown` hook); (T9) outbox entries without an id got a random id at load, unpersisted, so
a crash gave a double delivery (a deterministic id, outbox left dirty); (T10) the exit test never discarded its extra
NPCs (cleanup registered first, per-step guards). Two 2d-4 assertions changed in Task 9 (the outbox is emptied after
the save, not at delivery). Port defects fixed in 2d-6 (found in 2d-4 code, not 1.12.2 bugs): outbox mail was
delivered twice (or lost) around a crash and never expired. Final-review fixes (2d-6): (I-1) a working farmer could not
fight, flee or take shelter, because its job goal held `MOVE` for the whole harvest (the farmer's job goal now stands
down while the NPC is attacking, `farmer_fights_back_while_harvesting`; ledger ruling FR-a); (I-2) spawner adoption ran
once per load, so helpers whose chunks loaded later were orphaned and a second set spawned (adoption is re-checked before
each turn, `spawner_adopts_helpers_that_load_late`); (I-3) the three chunk-ticket release tests removed the ticket they
checked and healed on retry (a non-destructive `NpcChunkTickets.ownsTicket` probe; dropping the `forceChunk(false)` loop
in `release` now fails them); a helper's four `NpcSpawner*` keys are stripped by `CloneStore.cleanTags`.
Mutation checks: (T1) dropping the builder keys fails `puppet_and_builder_keys_kept`; (T2) five mutations, each
caught (e.g. `equalsIgnoreCase` → `equals` for the guard names); (T3) `equalsIgnoreCase` → `equals` fails the leader
test; (T4) ignoring `Delay` and ignoring the mode each fail their tests; (T5) record-before-give and a chained
`> 0` are caught; (T6) dropping `delete()` and re-adding the start-up clear are caught; (T7) the 1.12.2 chest
comparison fails five tests, the return-home and replant mutations fail theirs; (T8) the brief's two mutations and
three more are caught (the no-cooldown-start one only intermittently before the hook); (T9) taking at delivery fails
three outbox tests, border resistance 10 fails `border_survives_explosion`, skipping `hasReceived` and `describeNote`
always "dropped" are caught; (T10) `ONCE` → true fails the exit test.
Exit test `exit_jobs_story` (Task 10): a guard kills a zombie; a healer gives a survival player regeneration; a
conversation between two NPCs ends by starting a quest for the player; an item giver gives once and refuses the second
time; a spawner attacked by the player spawns its clone helper targeting the player; a farmer harvests wheat into a
chest; a follower walks to its leader; a 1.12.2 item giver clone with a 1.12.2 item in `igJobInventory` spawns with the
job and gives the upgraded item.
Deferred minors from 2d-6: (T1) `die()` passes `source.getEntity()` as the killer where 1.12.2 fell back to the
direct entity (taken in Task 8, still untested); `NpcLines.format` substitutes `&` last, so a player name containing
`&` is rewritten (1.12.2 the same); `JobInterface.root(in)` copies the whole root compound on every load; the job
hooks test discards entities inside a retried assertion block; `unported_job_keys_kept` locks the placeholder
behaviour. (T2) `LegacyNamesTest` pins only five names and none of the post-1.10 ones (`VindicationIllager`,
`EvocationFangs`, `Llama`, `Parrot`, `Vex`...), so a wrong-but-valid mapping would pass; the guard's old-flag expansion
is O(n·m) and builds ids before testing `wanted`; an unused `npc` local and out-of-order imports in a guard test; a
reflowed over-long line in the `NpcAttackSelector` class doc; the healer updates `nextDose` even when the goal start
is skipped. (T3) `followerStopsWhenLeaderKilled` starts the follower inside `followRange`, so only the leader and owner
asserts bite; no test that a leader hitting its follower is refused; `teleportNear` uses inline fully-qualified names
and can teleport over a drop into mid-air (1.12.2 the same); a dead FOLLOWER entry in `JobKept` and an out-of-order
import. (T4) cleanup runs only on success in the conversation tests (suite-wide pattern); no test that the quest
starts once, nor that `ConversationQuestTitle` is saved; `aiShouldExecute` does not advance `nextCheck` on true, so a
refused start rescans twice per call; blank lines and import order. (T5) no test of two NPCs sharing one giver id (a
timer giver with cooldown 0 could pay twice in one millisecond, 1.12.2 the same); a player is marked checked even when
a gift is refused, so must leave 10 blocks to be offered again (1.12.2 wording), and the full-inventory retry is tested
only through direct `offer` calls; an oversized stack is given as is (1.12.2); a dead ITEM_GIVER entry in `JobKept`.
(T6) no dimension-change test; `dropOwnedTicket` and
`isForced` test helpers live in `NpcChunkTickets`; inline fully-qualified names; a redundant re-force in
`inherited_ticket_survives_server_start`. (T7) a rejected stem fruit stays tracked and is retargeted forever; carrots
and potatoes yield one item (1.12.2 the same); the Range-32 scan of 65³ blocks runs in one tick per farmer (stagger or
sphere); `moveTo` re-paths every 2 ticks; the held item is lost on death or job change (1.12.2 the same); no test pins
the `MOVE` flag; `MOVE` at priority 4 delays shelter, panic and tactic goals until the walk ends (bounded by the
walk limit); `refreshHeldItem` sits between `applyInventory` and its javadoc. (T8) no failure-time cleanup in async
GameTests (suite-wide); `setGameMode(SURVIVAL)` could move into `survivalServerPlayer`; the `die()` direct-entity
fallback is untested; a missing clone is re-read from disk every turn; `LegacyEntityData` is public and could be
marked internal; a fresh spawner starts with no cooldown (1.12.2 started at now + cooldown). (T9) an integrated-server
owner's data lives in `level.dat`, written after the outbox, so a crash can lose that owner's outbox mail; the expiry
log line and server-start expiry are untested; the expiry line says "dropped" for mail received but not yet saved;
`KEPT` suffix needs a javadoc. (T10) cleanup steps not individually guarded beyond the fix; the 400-tick budget has no
measured margin; the clone fixture name `GtGiverClone` is shared with another test; an empty `clones/9` directory is
left. Still open from 2d-5: every minor in the 2d-5 list above (M3, the border TNT, is closed by ruling 15). Closed
from 2d-4: the outbox crash-window duplicate and outbox expiry.
Follow-ups: the job editors, bard music, the puppet and builder (stages 4/5), the `ChuckLoaders` cap and other
constants in a config slice, the item-giver, conversation and healer lines' bubbles.
Tests: JUnit 258 → 307, GameTests 532 → 618. Known flakes seen while building 2d-6 (each once, green on re-run):
`wanderer_outside_range_walks_home`, `exit_ranged_npc_shoots_then_switches_to_melee` and `exit_kill_loot_xp_respawn`.
Next slices: ~~**2d-2** clones~~ ✅; ~~**2d-3** dialogs
and quests (controllers, import of the 1.12.2 `customnpcs/` folder, `/noppes dialog|quest`)~~ ✅; ~~**2d-4**
transport, bank and mail (money, import of the 1.12.2 `.dat` files and player sections, `/moneynpc`, `/noppes
transport|bank|mail`)~~ ✅; ~~**2d-5** items and blocks without screens (waypoint, border, redstone, soulstones,
cloner, pather, teleporter, `Availability`)~~ ✅; ~~**2d-6** NPC jobs (guard, healer, farmer, follower, chunk loader,
conversation, item giver, spawner) and the mail outbox fixes~~ ✅. Next: **2d-7** roles (trader, follower, companion,
transporter, banker, postman, auctioneer), the border regions and a config slice (currencies, mail timings, commission,
the constants above); items and blocks that
only open a GUI, and the mounter, scripter, recipes and mailbox/bench screens, move to stages 3/4 and 5.
**Stage 2 exit criterion met** (wand placement, save/load, fighting, AI settings by command and by NBT); stage 2d
continues with the slices above.

1. ✅ Copy bucket A (`constants`, `markovnames`).
2. ✅ `EntityCustomNpc extends PathfinderMob`, entity type, attributes, spawn egg.
   Port `entity/data` (DataDisplay, DataStats, DataInventory, DataAI) with `ValueInput/ValueOutput`
   save/load. Copy the save format so old clone/NBT exports can be read.
3. ✅ Port `ai/**` goals.
4. ✅ Minimal renderer: humanoid model + skin texture from `DataDisplay` (no custom parts yet).
5. ✅ (as far as it goes) Items: NPC wand, mob cloner, scripter, mounter, teleporter. Data components for their state.
   Wand, cloner, teleporter, pather and soulstones done in 2d-5; the mounter and scripter are registered without
   behaviour (mounting in stage 3/4, scripter in stage 5), recipes and the cloner's picker in stage 4.
6. ✅ (as far as it goes) Blocks: the simple ones first (border, waypoint, redstone, mailbox, carpentry bench).
   Border, waypoint and redstone done in 2d-5; mailbox and carpentry bench are placeholder blocks until their screens
   (stage 4); the editors opened by placement are stage 4.
7. ✅ Brigadier `/noppes` command skeleton, enough to spawn/inspect NPCs (2d-1).
8. ✅ Server-side controllers in dependency order: Factions → Dialogs → Quests → Transport/Bank/Mail.
   `SavedData` + JSON import of the 1.12.2 `customnpcs/` world folder (dialogs and quests ✅ in 2d-3, kept in their
   1.12.2 folders instead of `SavedData`; transport, bank and mail ✅ in 2d-4, kept as overworld `SavedData` plus
   player attachments).
- **Exit:** an NPC can be placed with the wand, saves/loads, fights, and follows AI settings
  set by command or NBT. **Met in 2d-1** (items 1-4 and 7 done; 5, 6 and 8 continue in 2d and stages 3/4).

### Stage 3: networking
- Payload base: one `record XPayload(...) implements CustomPacketPayload` + `StreamCodec` per packet.
- Port in feature slices, not in bulk: wand/NPC edit packets first, then
  quests/dialogs/factions, then the rest. Write a small helper so the 223 server-bound packets
  become one-liners where they just carry an id + NBT.
- Permission checks (`CustomNpcsPermissions`) move to the server handlers.
- **Exit:** a client can request/receive NPC data. Ready for GUIs.

### Stage 4: GUIs + rendering
1. Port the widget toolkit (`shared/client/gui/**`) onto `GuiGraphics`.
2. NPC edit GUIs (`client/gui/mainmenu`, `advanced`, `roles`), then global GUIs (quests,
   dialogs, factions…), then player-facing GUIs (dialog, quest log, trader, bank).
3. Menus/containers for inventory GUIs.
4. Model parts + animation system (`client/model/**`, `client/layer/**`) on the
   1.21 render-state pipeline. OBJ models via NeoForge's OBJ loader.
5. Remaining blocks/items with custom renderers.
- **Exit:** feature parity for non-script gameplay.

### Stage 5: scripting
1. Copy `api` interfaces, fix leaked MC types.
2. Bundle Nashorn 15.7; port `ScriptController` and the executors.
3. Re-implement `api/wrapper/**` on 1.21 types; port `api/event` and the event hooks.
4. Script editor GUI; script-driven custom GUIs/overlays.
5. Regression corpus: collect real scripts from the community and run them headless
   via GameTests.

### Cross-cutting
- **Mixins:** add `customnpcs.mixins.json` only when the first unavoidable one appears.
  Prefer ATs (`META-INF/accesstransformer.cfg`) and NeoForge events.
- **Assets (56 MB):** textures/sounds/lang copy straight over. Lang `.lang` → `.json`
  (script it). Blockstates/models need 1.21 formats and item-model definitions.
  Texture paths `textures/blocks` → `textures/block`, `items` → `item`.
- **1.21.11 naming:** Mojang renamed `ResourceLocation` → `Identifier` in 1.21.11. Old
  tutorials/1.21.1 code will not compile verbatim.
- **Tests:** GameTests per stage (spawn NPC, save/load roundtrip, quest completion).
