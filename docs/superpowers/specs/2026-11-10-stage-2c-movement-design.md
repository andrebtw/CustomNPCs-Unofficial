# Stage 2c: NPC movement AI, design

Date: 2026-11-10. Follows stage 2b (`docs/superpowers/specs/2026-11-08-stage-2b-combat-design.md`,
four slices, done at `e79f89a`). Spec it belongs to: `docs/PORTING_PLAN.md`, Stage 2 ("an NPC ...
follows AI settings set by command or NBT").

## Intent

The human partner wants the port to behave the same as the 1.12.2 mod. Stage 2b made NPCs fight;
2c makes them move the way 1.12.2 NPCs do when they are not fighting. After 2c an NPC configured
through NBT (`/summon`, `/data`) stands at its post facing the way it was set, looks around or
watches players, walks back to its post when displaced, wanders inside its range or walks a
patrol path, uses or breaks doors, swims or sinks, hides from night or sun, flies or swims if its
movement type says so, and can carry a rider it lets steer.

**Source of truth:** `/home/andre/Documents/CustomNPCs-Unofficial` (master, read-only). Behaviour,
NBT keys, defaults and value ranges come from there. The `origin/1.20.1` branch may only be read to
see how a concept maps to Mojang names. Only code from that repo (CC BY-NC 3.0) and the NeoForge
MDK may be copied. No decompiled jars, no CannibalVox code.

**Rulings policy (human partner):** explicit rulings beat 1.12.2. Obvious 1.12.2 bugs are fixed;
quirks that hurt players take the player-friendly option; plain design choices stay as 1.12.2.
Anything that needs a real decision not yet made is asked, not guessed.

## Where it comes from (1.12.2)

- `entity/data/DataAI`: the movement keys (already loading and saving since 2b-1) and the path
  helpers `getMovingPath`, `getCurrentMovingPath`, `incrementMovingPath`, `decreaseMovingPath`,
  `getDistanceSqToPathPoint`, `startPos`, `shouldReturnHome`.
- `entity/EntityNPCInterface`: `updateTasks()` (the goal list and its order), `addRegularEntries`,
  `doorInteractType`, `seekShelter`, `setMoveType`, `getStartXPos/YPos/ZPos` and
  `calculateStartYPos`, `isVeryNearAssignedPlace`, `isWalking`, `addVelocity`, `setJumping`,
  `collideWithEntity`/`applyEntityCollision` (`CanBeCollide`), `addInteract`/`isInteracting`,
  `getBlockPathWeight`, `canBreatheUnderwater`, `isPushedByWater`, `getControllingPassenger`
  (`MountControl`), `setDead` (dismount), `reset()` (return to start, `HomeDimensionId`).
- `entity/EntityNPCFlying`: `canFly`, the flying/swimming `travel`, no fall damage while flying.
- `ai/movement`: `EntityAIReturn`, `EntityAIWander`, `EntityAIMovingPath`, `EntityAIWaterNav`,
  `EntityAIMoveIndoors`; `ai/EntityAIFindShade`, `ai/EntityAIBustDoor`, `ai/FlyingMoveHelper`;
  `ai/target/EntityAILook`, `ai/target/EntityAIWatchClosest`; `ai/selector/NPCInteractSelector`.
- `CustomNpcs.NpcNavRange` (config, default 32, minimum 16): the navigation reach.

### What a default 1.12.2 NPC actually does

Defaults: `MovingState` 0 (standing), `StandingState` 0, `ReturnToStart` true, `CanSwim` true,
`DoorInteract` 2 (none), `FindShelter` 2 (none), `stopAndInteract` true, `MovementType` 0 (ground),
offsets 5/5/5 (block centre). Such an NPC:

- stands on the centre of its start block and **walks back to that exact spot when displaced**
  (`EntityAIReturn`, moving type 0: anything farther than 0.1 block sideways or 0.6 vertically);
- **is not shoved by entities walking into it** while idle (`addVelocity` only applies while
  "walking": moving type not standing, attacking, or following a path); knockback, explosions and
  water still move it (1.12.2 set their motion directly);
- now and then turns its head to a random direction (`EntityAILook`, 0.4 % a tick when idle) and
  sometimes watches a living entity within 5 blocks for 3 to 6 seconds (`EntityAIWatchClosest`,
  0.2 % a tick);
- floats in water and lava (`EntityAIWaterNav`), opens no doors, seeks no shelter;
- stops and looks at a player who right-clicks it (`addInteract`, `stopAndInteract`).

It is still harmless. Today's port only floats and runs vanilla `LookAtPlayerGoal` /
`RandomLookAroundGoal`, so the default NPC changes in 2c: returning to its spot and refusing
shoves are 1.12.2 default behaviour and are goals of this stage.

## Goals

1. **Start position and home** (`EntityNPCInterface.getStart*Pos`): the home point is the start
   block plus `PositionOffsetX/Z / 10` sideways (5 = centre) and, vertically, the top of the
   collision boxes found by scanning down from the start block (`calculateStartYPos`; a swimming
   NPC skips water at or above its start). `reset()`, the return goal, the tactics that already
   use the start (Dodge calm-down, Commander, near-home selector) and the path code all use this
   one point. The home dimension is the dimension the NPC was first added in. **Human partner
   ruling (2026-11-09):** it is saved twice: the 1.12.2 int `HomeDimensionId` (0 overworld,
   -1 nether, 1 end; written only for those three) so 1.12.2 exports still load, and a new string
   key `HomeDimension` with the full dimension id, which wins when present, so modded and datapack
   dimensions work. An NPC with neither key (or an unknown int) takes its current dimension.
   Return-to-start and
   `reset()` take an NPC that is in another dimension back to its home dimension (closes the 2b-3
   ruling "same dimension only").
2. **Standing and looking** (`StandingState`, `Orientation`; replaces the vanilla look goals):
   - 0 (GUI "body"): random looks as above, plus watch-closest.
   - 1 (GUI "manual"): body and head held at `Orientation`; no watch-closest.
   - 2 (GUI "stalking"): always looks at the closest player within 16 blocks; watch-closest kept.
   - 3 (GUI "head"): random head turns inside the arc 1.12.2 computes around `Orientation`
     (`orientation + 36°` to `orientation + 144°` in its trigonometric convention); no
     watch-closest.
   - 4 (scripts only, "eye rotation"): body held at `Orientation`, head follows the closest
     player within 16 blocks.
   - While interacting the NPC looks at the closest interacting entity within 12 blocks
     (farther ones are dropped). Looks are skipped while attacking, while the NPC has a path, and
     while killed. The orientation is applied on load for types 1, 3 and 4 (1.12.2 load).
3. **Interacting** (`stopAndInteract`, `addInteract`, `isInteracting`): a player right-clicking a
   living NPC (and, in goal 6, a wandering NPC meeting another) makes it stop its path and count
   as interacting: for 2 seconds after the last interaction, or up to 9 seconds while the
   interacting entity stays alive, connected and within 12 blocks. Interacting NPCs do not
   wander, walk their path or return home, and look at their partner. Not while attacking, not
   with `AIDisabled`, not with `stopAndInteract` off.
4. **Pushes and jumps** (`isWalking`, `addVelocity`, `setJumping`, `CanBeCollide`): entity
   collisions push the NPC only while it is "walking" (moving type wander/path, attacking,
   following, or holding a path) and not killed; jumps are refused unless walking or in a
   liquid; with `CanBeCollide` false the NPC neither pushes nor is pushed by entities.
5. **Return to start** (`EntityAIReturn`, all of it): runs when `ReturnToStart` is on (and no
   owner/job seam blocks it), the NPC is not riding, killed, interacting or already pathing:
   - not in combat: moving type 0 returns when not at the home point; type 1 when outside
     `WalkingRange` of home (horizontal); type 2 when the current path point is beyond the
     navigation reach; any type when in the wrong dimension;
   - in combat: remembers where the fight started and only pulls the NPC back (dropping its
     target) when it is farther from that point than `2 × AggroRange` (plus `WalkingRange` for
     wanderers); after the fight it walks back to where the fight started; `OnAttack` 1 (panic)
     never returns while burning or holding a target; `OnAttack` 2 (retreat) stops returning
     inside aggro range of home;
   - walks at speed multiplier 2.0 by intermediate points when the goal is beyond the navigation
     reach, retries when stuck (alternating straight and "towards" points, up to 5 times), and
     teleports to the point when no path can be built or after 600 ticks (1.12.2 BetaZavr
     behaviour); the last 1.5 blocks are a direct approach that snaps onto the home point;
   - skips the return while sheltering (`FindShelter` 0 at night or in rain, 1 by day), see goal 8.
6. **Wander and moving paths** (`MovingState` 1 and 2):
   - Wander (`EntityAIWander`): picks a random point inside `WalkingRange` of home (falls back
     towards home when near the edge, home itself after 10 tries), at most the navigation reach
     away; with `MovingPause` it starts only 1 tick in 80. With `npcInteracting` it sometimes
     walks to a nearby NPC instead (same rules as `NPCInteractSelector`: not aggressive to it,
     both `stopAndInteract`, not attacking, alive) and, once within 3.5 blocks, both count as
     interacting (goal 3). Not while riding, interacting, or idle for 100+ ticks.
   - Moving path (`EntityAIMovingPath`): `MovingPathNew` points, the first always being the start
     position; `MovingPatern` 0 loops, 1 goes back and forth; `MovingPos` is the next index; with
     `MovingPause` it starts 1 tick in 40; up to 3 retries per point, a point counts as reached
     within √3 blocks. A fight (unless `OnAttack` 3) or an interaction steps `MovingPos` back so
     the NPC resumes the point it was heading to.
   - `DataAI` gains the 1.12.2 path helpers; `getMovingPath()` returns copies, not the live
     arrays (closes the 2b-1 deferred minor).
7. **Doors and water**:
   - `DoorInteract` 1 opens doors (vanilla open-door behaviour, closing behind), 0 breaks wooden
     doors after 240 ticks with the crack overlay and sounds (`EntityAIBustDoor`), 2 neither;
     pathing through doors only when 0 or 1. Not for flying/swimming NPCs.
   - `CanSwim` (ground NPCs): floats in water and lava when on, or when pressed against a wall;
     otherwise sinks. `AvoidsWater` sets the water path malus as 1.12.2 does (on: vanilla
     malus, off: 0, i.e. walks through water freely).
8. **Shelter** (`FindShelter`):
   - 0 (night): at night or in rain, an NPC under open sky or in light 8 or less walks to a dark
     covered spot within 10 blocks (`EntityAIMoveIndoors`).
   - 1 (day): by day, a ground NPC avoids sunlit paths (vanilla restrict-sun) and an NPC under
     open sky walks to a dark covered spot (`EntityAIFindShade`).
   - The "dark spot" test is 1.12.2 `getBlockPathWeight` (brightness − 0.5, +10 on opaque
     blocks; below 0 counts as dark).
9. **Movement types** (`MovementType`, `EntityNPCFlying`): 1 flies (flying navigation, the
   1.12.2 flying move helper, no gravity-style travel, no fall damage, wander targets up to
   0.75 × `WalkingRange` above home), 2 swims (water-bound navigation, breathes underwater, not
   pushed by water, sinks at 0.15 a tick out of water, prefers water blocks), 0 walks. The
   navigation is swapped when the type changes (1.12.2 `updateTasks`).
10. **Mounts**: `MountControl` lets a mob riding the NPC steer it (1.21 `Mob.getControllingPassenger`
    gated on the key; 1.12.2 default off). Players never steer an NPC: 1.12.2 only returned an
    `EntityLiving` passenger, and 1.12.2 players are not `EntityLiving`; a player rider leaves the
    NPC on its own AI. A killed NPC drops its rider and leaves its mount
    (1.12.2 `setDead`; closes the 2b-3 ruling "a killed body stays mounted"). Riding NPCs do not
    wander, walk their path or return home, and `reset()` does not teleport them.
11. **Navigation reach**: paths may reach `NpcNavRange` (32, the 1.12.2 default) without changing
    the aggro range 2b uses for targeting.
12. **Tests**: JUnit for the pure parts (home point maths, path index stepping for both patterns,
    `getMovingPath` copies, `HomeDimensionId` round trip, look-arc maths). GameTests on the
    dedicated server for each behaviour above, including a default-NPC acceptance test (stands,
    returns when displaced, refuses a shove, never attacks).

## Non-goals (later stages)

- Lines and chat bubbles: the "... ... ..." two meeting NPCs say, attack/interact lines (stage 3/4
  networking and rendering). The meeting itself (walk over, stop, face each other) is in.
- Dialogs, roles and jobs on right-click; following an owner (`EntityAIFollow`), builder/farmer
  checks in `shouldReturnHome` (seams only, as in 2b).
- Animations (`MoveState`/`animationType`, walking animations, `EntityAIAnimation`), `LookPos`
  head pose, `PositionOffsetY` (render-only in 1.12.2), the riding hitbox shrink, the solid
  hitbox (`HitboxState` 2 riding on top of NPCs), client path display (`PacketNpcNavigation`),
  the client `Walking`/`Interacting` flags: stage 4.
- The mounter tool, the `/noppes` commands, scripted events (`NpcEvent`, collide events): later
  stages. Mounting in tests uses `startRiding` / vanilla `/ride`.
- `ActiveRange`, `AvoidsSun`, `ReactsToFire`: 1.12.2 only saves them; they keep round-tripping.
- A config file for `NpcNavRange` (a constant now; the config arrives with the other 1.12.2
  config options).

## Anti-goals (would be a failure even if it works)

- A default NPC that differs from a default 1.12.2 NPC: wanders, drifts from its spot, gets
  shoved around, opens or breaks doors, or attacks.
- NPCs that wander or patrol out of their range without coming back, or that pile up stuck
  against walls for good (the 600-tick give-up must hold).
- Renamed or restructured NBT keys; keys nested where 1.12.2 had them flat.
- Client-only classes reachable from common code.
- Mixins or access transformers without a ledgered reason that no event/hook exists.
- Rebuilding goals every tick or per-tick allocations in hot paths that would make 100 idle NPCs
  noticeably expensive.

## Constraints

- NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment. Check APIs in
  `build/moddev/artifacts/neoforge-21.11.48-sources.jar`, extracted into the scratchpad, never
  from memory.
- Same patterns as 2b: data POJOs with `onChange`, `ValueInput`/`ValueOutput`, goals rebuilt on
  the next tick after a data change (`rebuildGoals`, 1.12.2 `updateTasks`).
- TDD: a failing GameTest or JUnit first. Suite today: 98 JUnit + 162 GameTests; it stays green
  and the GameTests run 3 times at the end of each slice.
- Commit locally after each task; never push until the human partner says so.

## Slices (each with its own plan, ledger and exit check)

1. **2c-1 Standing, home and interaction:** goals 1, 2, 3, 4, 5 (moving-type 0 branch, combat
   leash, give-up, dimensions), 11, and the default-NPC part of 12.
   Exit: a default NPC stands on its block centre, faces/looks per `StandingState`, walks back
   (or is teleported back after the give-up) when moved, refuses a shove, stops and looks at a
   right-clicking player; a fighting NPC is pulled back past `2 × AggroRange` and returns to where
   the fight began; an NPC in another dimension goes home on reset.
2. **2c-2 Wander and moving paths:** goal 6 and the moving-type 1/2 branches of goal 5.
   Exit: a wandering NPC stays within `WalkingRange` over a long run and meets another NPC; a
   path NPC visits its points in loop and back-and-forth order, resumes after a fight, and
   `getMovingPath()` can no longer be changed from outside.
3. **2c-3 Doors, water, shelter and mounts:** goals 7, 8, 10.
   Exit: an NPC with `DoorInteract` 1 walks through a closed door, 0 breaks it, 2 is stopped;
   `CanSwim` off sinks; shelter seekers end up under cover; a killed rider is dismounted; a
   `MountControl` NPC is steered by its mob rider, one without it is not.
4. **2c-4 Flying and swimming NPCs:** goal 9.
   Exit: a flying NPC wanders in the air without falling or taking fall damage and returns
   home; a swimming NPC stays in water and breathes there; switching the type at runtime swaps
   the navigation.

## Decisions made by the builder of this design (not by the human partner)

- **The default NPC changes** (returns to its spot, refuses shoves, 1.12.2 look goals instead of
  vanilla ones): this is what default 1.12.2 NPCs do, so it follows the "behave like a default
  1.12.2 NPC" rule rather than today's port.
- **Fix: `FindShelter` 0 works in the overworld.** 1.12.2 `EntityAIMoveIndoors` and the shelter
  check in `EntityAIReturn` test `provider.hasSkyLight()` where vanilla's `hasNoSky()` was meant,
  so night shelter only ever ran in dimensions without skylight. Obvious bug, fixed.
- **Door busting respects `mobGriefing`** (player-friendly, consistent with the 2b-4 ruling that
  NPC explosions only break blocks with `mobGriefing`). 1.12.2 ignored it.
- **Two meeting NPCs show no line yet** (chat bubbles are networking/rendering); everything else
  about the meeting is ported.
- **Right-click "stop and look" is ported now** because it is movement behaviour; what a
  right-click opens (dialogs, roles, the wand editor) stays in later stages. Right-clicking a
  killed body still opens its corpse loot (2b-3) and does not count as an interaction.
- **`NpcNavRange` is a constant 32** until the config stage.
- **The return give-up teleport is kept** (1.12.2 design, it prevents stuck NPCs).
- **`HomeDimensionId` is ported in 2c-1** with the rest of the home logic.

## Left to the planner/builder

- How each 1.12.2 `EntityAIBase` maps onto a 1.21 `Goal` (flags from `AiMutex`: PASSIVE → MOVE,
  LOOK → LOOK) and the priority numbers, keeping the 1.12.2 order (water float, return, look
  goals, doors, shelter, combat response, wander/path) relative to the 2b goals already present.
- Whether vanilla `OpenDoorGoal`/`BreakDoorGoal`/`RestrictSunGoal`/`FleeSunGoal` are reused or the
  1.12.2 goals are ported, as long as the behaviour above holds.
- How flying travel and the flying move helper map onto 1.21 (`FlyingMoveControl`,
  `FlyingPathNavigation`, `WaterBoundPathNavigation`, `setNoGravity`, a `travel` override).
- How the navigation reach of 32 is achieved without widening targeting (e.g. the navigation's
  required path length rather than `FOLLOW_RANGE`).
- How the body yaw for fixed orientations reaches the client (vanilla body rotation control
  otherwise drifts the body towards the head); manual `runClient` checks cover what tests cannot.
- Exact semantics where only the 1.12.2 code is clear (e.g. `isMoving`, the look arc angles);
  the 1.12.2 code decides.
