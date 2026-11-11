# Stage 2c-3: Doors, Water, Shelter and Mounts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ground NPCs float or sink by `CanSwim`, path through water by `AvoidsWater`, open (`DoorInteract` 1) or break (0) wooden doors, seek shelter at night/in rain (`FindShelter` 0) or from the sun (1); a mob riding an NPC steers it only with `MountControl`, and a killed NPC drops its rider and leaves its mount.

**Architecture:** `rebuildGoals` gains the 1.12.2 `doorInteractType()` and `seekShelter()` steps between the look goals and the combat response, and replaces vanilla `FloatGoal` with a port of `EntityAIWaterNav`. Doors reuse vanilla `OpenDoorGoal`/`BreakDoorGoal`, and the sun avoidance reuses vanilla `RestrictSunGoal`. Night and day shelter share one new `NpcShelterGoal`, which also owns the shelter check `NpcReturnGoal` calls. 1.12.2 `getBlockPathWeight` becomes the NPC's `getWalkTargetValue`. Mounts take two entity overrides: `getControllingPassenger` gated on `MountControl`, and a dismount when the NPC enters the killed state.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment; JUnit 5; NeoForge GameTests.

**Spec:** `docs/superpowers/specs/2026-11-10-stage-2c-movement-design.md` (goals 7, 8, 10; slice 2c-3 exit).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial` (master):
- `ai/movement/EntityAIWaterNav.java`, `ai/movement/EntityAIMoveIndoors.java`, `ai/EntityAIFindShade.java`, `ai/EntityAIBustDoor.java`.
- `ai/movement/EntityAIReturn.java` lines 68-73: the shelter checks.
- `entity/EntityNPCInterface.java`: `updateTasks` (2133-2158), `doorInteractType` (733), `seekShelter` (1799), `getBlockPathWeight` (793), `setDead` (1880), `onDeathUpdate` (1249), `getControllingPassenger` (2343), `shouldDismountInWater` (2023).
- `entity/data/DataAI.java`: `setAvoidsWater` (306).

## Global Constraints

- **Sources:**
  - The 1.12.2 repo above is the source of truth; never modify it. Read its `origin/1.20.1` branch only to map names.
  - Copy code only from that repo (CC BY-NC 3.0) and the NeoForge MDK. No decompiled jars, no CannibalVox code.
- **APIs:** check them in `build/moddev/artifacts/neoforge-21.11.48-sources.jar`, extracted into the scratchpad `src/` (extract again if missing), never from memory.
- **NBT keys:** unchanged and flat: `DoorInteract`, `CanSwim`, `AvoidsWater`, `FindShelter`, `MountControl`. They already load and save since 2b-1.
- **Goals:**
  - Goals are rebuilt on the next tick after a data change (`rebuildGoals`). A rebuild does **not** replace or stop the navigation. Any navigation setting a rebuild depends on must be set on every rebuild, both on and off.
  - `stop()` runs on preemption and on `clearGoals`.
  - Priorities after this slice: water 0, return 1, watch-closest 3, look 4, door 5, restrict-sun 6, shelter 6, sprint 7, pounce/panic 8, tactic 9, wander/path 10.
- **Tick rates:**
  - 1.21 checks idle goals every 2 ticks, 1.12.2 every 3. None of this slice's goals has a random start roll, so nothing needs the 1.5 scaling.
  - A goal that acts every tick in 1.12.2 (`updateTask`) must return `requiresUpdateEveryTick() == true`.
- **Movement:** walk onto a target block with `moveTo(x, y, z, 0, speed)` (accuracy 0), as 1.12.2 `tryMoveToXYZ` did.
- **Hot paths:** no per-tick allocations for idle default NPCs. A default NPC gets no door or shelter goal.
- **TDD:**
  - A failing GameTest or JUnit test comes first, watched failing for the right reason.
  - A test that passes before the change is a guard. Prove it with a mutation check and ledger the result.
  - Suite before this slice: 114 JUnit + 231 GameTests. It stays green. Known pre-existing flakes (not ours): `spawn_cycle_day_respawns_by_day`, `exit_kill_loot_xp_respawn`.
- **Shell:** `set -o pipefail` in every piped command. Send long output to files and read the tail.
- **Commits:** commit locally after each task; never push.
- **GameTest rules:**
  - Arena layout: the floor top is at y 0. NPCs spawned at y 1 drop one block. The feet layer is `CENTER.below()` (rel y 0).
  - Spawning: set NPC data at spawn. `GameTestHelper.spawn` makes mobs persistent.
  - Never register `onEachTick` inside a scheduled callback. NoAI mobs never move.
  - `TestPlayer` is not a `ServerPlayer`. The GameTest clock runs faster than wall time.
  - Light updates lag block placement by a few ticks. Build structures at tick 0, and assert on light-dependent behaviour only after 20 or more ticks.
  - Time of day, weather and game rules are set per environment, never inside a test. Tests in one environment run in parallel in the same level.

## Proposed rulings (need the user's OK before execution)

1. **Door-busting sounds are the zombie door sounds (1.12.2 bug fix).** 1.12.2 `EntityAIBustDoor` fired level events 1010 and 1012. Those ids came from older Minecraft; in 1.12.2 and 1.21, 1010 is the jukebox "play song" event, and in 1.21 1012 is unused. The port reuses vanilla `BreakDoorGoal`, which plays 1019 (zombie hits a wooden door) and 1021 (door crash), plus the 2001 break particles. Cost if wrong: none (1.12.2 played no door sound at all).
2. **The return goal's shelter check reads the home block by floor (1.12.2 bug fix).** 1.12.2 cast the home point to `int`, which picks the neighbouring block at negative x or z, so the sky and light test read the wrong block there. The port uses `BlockPos.containing(homePoint)`. Cost if wrong: none.
3. **Door goals need a ground navigation (port mechanics, same outcome as 1.12.2).** 1.12.2 skipped doors for flyers (`canFly()`), and its door goals did nothing with a swimmer navigation. The port adds the door goal and sets `setCanOpenDoors` only when the navigation is a `GroundPathNavigation`, because the vanilla door goals throw otherwise. 2c-4 swaps the navigation before this step. Cost if wrong: none.
4. **Kept as 1.12.2 (no change asked):**
   - **Walk targets:** `getBlockPathWeight` becomes the NPC's walk-target value (light − 0.5, +10 on opaque blocks; for `MovementType` 2: 10 on water, else 0). 2c-2's wander picks now favour lit spots, as 1.12.2's random-position search did.
   - **Swimming:** a `CanSwim`-off NPC still plans paths across water, because 1.12.2 always enabled swimming in the navigation; it sinks and walks the bottom. `AvoidsWater` off (the default) sets the water malus to 0, so default NPCs walk through water freely.
   - **Floating:** the NPC floats in any water depth (1.12.2 `isInWater`), not just above vanilla's depth threshold.
   - **Night shelter:** an NPC in a covered spot with light 8 or less keeps moving between dark covered spots within 10 blocks all night.
   - **Return blocked:** the return goal is skipped while the home is exposed, before the combat leash check (1.12.2 order).
   - **AIDisabled:** NPCs seek no shelter but still use doors.
   - **Helmet:** `FindShelter` 1 avoids sunlit paths only with an empty head slot (vanilla `RestrictSunGoal`, as 1.12.2 `EntityAIRestrictSun`).
   - **Killed riders:** `SpawnCycle` 3/4 bodies drop their rider when vanilla removes them after 20 ticks; other cycles drop it at once.
   - **Steering:** uses the 1.21 mechanism. The rider's navigation and move control become the mount's, and the mount's MOVE/LOOK/JUMP goals pause while it is steered.
   - **Riders in water:** they stay on when the NPC is underwater; the NPC type is not in `DISMOUNTS_UNDERWATER`, which matches 1.12.2 `shouldDismountInWater` false.

Already decided in the spec (not re-asked):
- `FindShelter` 0 works in the overworld (fixes the `hasSkyLight` bug).
- Door busting needs `mobGriefing`; vanilla `BreakDoorGoal` checks it through `CommonHooks.canEntityDestroy`.
- Players never steer.
- Riding NPCs do not wander, walk a path or return, and `reset()` does not teleport them. All of this was done in 2c-1/2c-2.

## Review Focus

1. **`DoorInteract` changed at runtime (1 → 2, 2 → 0):** the navigation's door flag must follow. The port keeps the navigation across rebuilds, while 1.12.2 replaced it. Covered by Task 2 `door_interact_change_updates_navigation`.
2. **A goal rebuild while the NPC stands in an opened doorway:** `OpenDoorGoal.stop()` closes the door on it, and the NPC must not be trapped. Covered by Task 2 `rebuild_in_doorway_does_not_trap_npc`.
3. **Iron doors and already-open doors:** an iron door is never opened or broken, and an open door is walked through even with `DoorInteract` 2. Covered by Task 2 `iron_door_is_neither_opened_nor_broken` and `open_door_is_passed_without_door_interact`.
4. **Nothing to shelter in, or shelter not needed:** the NPC stays put and does not wander off. By day, a `FindShelter` 0 NPC still walks home, and `AIDisabled` NPCs seek no shelter. Covered by Task 3 `no_shelter_in_reach_stays`, `night_shelter_npc_returns_by_day` and `ai_disabled_npc_seeks_no_shelter`.
5. **The steering rider is killed or dismounts:** the mount gets its own AI back and walks home. Covered by Task 4 `killed_rider_releases_controlled_mount`.

---

### Task 1: Water: `CanSwim` and `AvoidsWater`

**Files:**
- Create: `src/main/java/noppes/npcs/ai/movement/NpcWaterNavGoal.java`
- Create: `src/main/java/noppes/npcs/gametest/NpcWorldGameTests.java`, with registers `FUNCTIONS` (arena, 400 ticks) and `LONG` (arena, `NpcMovementGameTests.LONG_TICKS`). The `NOON`, `MIDNIGHT`, `RAIN` and `NO_GRIEFING` registers come in later tasks.
- Modify: `src/main/java/noppes/npcs/entity/EntityCustomNpc.java` (`rebuildGoals`: `FloatGoal` → `NpcWaterNavGoal`, water malus).
- Modify: `src/main/java/noppes/npcs/gametest/NpcGameTests.java` (register the new class's registers).

**Interfaces:**
- Produces:
  - `NpcWaterNavGoal(EntityCustomNpc npc)`: flags `JUMP`. The constructor calls `npc.getNavigation().setCanFloat(true)` (1.12.2 always did, even with `CanSwim` off). `requiresUpdateEveryTick()` returns true.
  - Test helpers in `NpcWorldGameTests`:
    - `pool(GameTestHelper h, int depth)`: a 3×3 pool of water source blocks at rel feet layers `0..depth-1`, centred on `CENTER`, walled with stone up to the same height.
    - `ledgePool(GameTestHelper h)`: a 7×7 stone block at feet layers 0-1 with a 3×3 water hole in the middle, 2 deep. The ground around the hole is level with the water surface.

Semantics (1.12.2 `EntityAIWaterNav`):
- `canUse`: `(npc.isInWater() || npc.isInLava()) && (npc.ai.canSwim() || npc.horizontalCollision)`.
- `tick`: `if (random.nextFloat() < 0.8f) npc.getJumpControl().jump()`.
- `rebuildGoals`:
  - Add the water goal at priority 0 for every NPC. The `MovementType` 1/2 exceptions come in 2c-4.
  - Set the malus with `setPathfindingMalus(PathType.WATER, ai.isAvoidsWater() ? PathType.WATER.getMalus() : 0.0f)` on every rebuild.

- [ ] **Step 1: Write the failing GameTests:**
  - `can_swim_off_sinks`: `pool(h, 3)`. The NPC has `CanSwim` false and is spawned at rel y 2.5 in the pool. Over ticks 80-120 its feet stay below rel y 0.6.
  - `can_swim_on_floats`: same pool with the default `CanSwim`. Over ticks 60-200 its feet stay above rel y 1.4.
  - `non_swimmer_floats_against_wall`: `ledgePool(h)`. A path NPC (`MovingState` 2, `CanSwim` false, `ReturnToStart` off) starts in the hole. Point 1 is on the ledge at rel feet (3, 2, 0). Within 300 ticks it stands on the ledge (feet ≥ rel y 2, within 1.5 of point 1).
  - `avoids_water_sets_water_malus`: a default NPC has water malus 0 after tick 3. Set `AvoidsWater` true: malus `PathType.WATER.getMalus()` after the rebuild. Set it false again: 0.
- [ ] **Step 2: Run, expect FAIL.**
  - Command: `./gradlew runGameTestServer > $L/t1.log 2>&1; grep -E "failed|passed|required tests" $L/t1.log | tail -30`.
  - `can_swim_off_sinks` fails because `FloatGoal` floats every NPC. `avoids_water_sets_water_malus` fails on 8.0 ≠ 0.
  - `can_swim_on_floats` and `non_swimmer_floats_against_wall` pass (guards). After Step 3, mutation-check the second one: without the `horizontalCollision` clause it must fail. Ledger the result.
- [ ] **Step 3: Implement** `NpcWaterNavGoal` and the two `rebuildGoals` changes. Remove the `FloatGoal` import.
- [ ] **Step 4: Run the whole suite** (`$L/check.sh`), expect PASS.
- [ ] **Step 5: Commit**: "Port the 1.12.2 water goal and AvoidsWater malus".

### Task 2: Doors

**Files:**
- Modify: `EntityCustomNpc.rebuildGoals`. This is 1.12.2 `doorInteractType()`, placed after the look goal and before `addResponseGoals()`.
- Modify: `NpcWorldGameTests`: tests, plus the `NO_GRIEFING` register. `NpcGameTests` registers an environment with `TestEnvironmentDefinition.SetGameRules(new GameRuleMap.Builder().set(GameRules.MOB_GRIEFING, false).build())` and runs `NO_GRIEFING` in the arena for `LONG_TICKS`.

**Interfaces:**
- Consumes: `NpcMovementGameTests.pathNpc(h, pattern, BlockPos... relFeet)`, `feet(dx, dz)`, `centre(h, relFeet)`, `horizontalTo`.
- Produces: test helpers in `NpcWorldGameTests`:
  - `room(GameTestHelper h, Block door)`: a stone ring two blocks high (feet layers 0-1) around the 5×5 interior centred on `CENTER`, with walls at |dx| = 3 or |dz| = 3. Its only gap is a door (both halves, `FACING` EAST, closed) at rel feet (3, 0, 0), or no door when `door` is null.
  - `BlockPos OUTSIDE = feet(7, 0)`.
  - `doorClosed(h)` and `doorPresent(h)`, read at rel feet (3, 0, 0).

Semantics:
- `if (getNavigation() instanceof GroundPathNavigation nav)` (ruling 3):
  - `nav.setCanOpenDoors(ai.getDoorInteract() != 2)` on every rebuild (1.12.2 `setBreakDoors(aiDoor != null)`).
  - `DoorInteract` 1 → `goalSelector.addGoal(5, new OpenDoorGoal(this, true))`.
  - `DoorInteract` 0 → `goalSelector.addGoal(5, new BreakDoorGoal(this, difficulty -> true))`. 1.12.2 had no difficulty gate; `mobGriefing` is checked by vanilla.

- [ ] **Step 1: Write the failing GameTests.** Every walker is a path NPC: `pathNpc(h, 0, OUTSIDE)` with `ReturnToStart` off, so the return give-up never teleports it.
  - `door_interact_1_opens_and_closes`: `room(h, OAK_DOOR)`, `DoorInteract` 1. The NPC gets within 1.5 of `OUTSIDE`. Within 60 ticks after its first visit, `doorClosed(h)` holds.
  - `door_interact_0_breaks_wooden_door` (LONG): `room(h, OAK_DOOR)`, `DoorInteract` 0. `doorPresent(h)` still holds at tick 200, because breaking takes 240 ticks after first contact. The door is gone and the NPC reaches `OUTSIDE` before tick 1400.
    - Known risk: `BreakDoorGoal` does not hold the navigation. If the path goal's stuck detection and 3 retries walk the NPC away before the 240 ticks are up, stop, ledger what you saw, and ask before changing the path goal. A vanilla zombie hits the same interplay.
  - `door_interact_2_is_stopped` (LONG): `room(h, OAK_DOOR)`, default `DoorInteract`. Through tick 1400 the NPC never has |dx| ≥ 3 and the door stays closed.
  - `door_breaker_respects_mob_griefing` (NO_GRIEFING): same as the `DoorInteract` 0 test. Through tick 1400 the door stays and the NPC stays inside.
  - `iron_door_is_neither_opened_nor_broken` (LONG): two rooms side by side, built with offset variants of `room`, each with an `IRON_DOOR`. One NPC has `DoorInteract` 0, the other 1. Through tick 1400 both stay inside, and both doors stay present and closed.
  - `open_door_is_passed_without_door_interact`: `room(h, OAK_DOOR)` with the door set `OPEN` at spawn, default `DoorInteract`. The NPC reaches `OUTSIDE`.
  - `door_interact_change_updates_navigation`: spawn with `DoorInteract` 1. At tick 5, `getNavigation().getNodeEvaluator().canOpenDoors()` is true. Set 2: at tick 10 it is false. Set 0: at tick 15 it is true again.
  - `rebuild_in_doorway_does_not_trap_npc`: `DoorInteract` 1 room. On the first tick the door is open with the NPC within 1 block of the door, toggle `ai.setCanSprint(true)`, which rebuilds the goals and lets `OpenDoorGoal.stop()` close the door. The NPC still reaches `OUTSIDE` by tick 400.
- [ ] **Step 2: Run, expect FAIL.**
  - These fail: `door_interact_1_*`, `door_interact_0_*`, `door_interact_change_*` and `rebuild_in_doorway_*`, because no goal opens doors and the navigation flag is never set.
  - These are guards: `door_interact_2_is_stopped`, `door_breaker_respects_mob_griefing`, `iron_door_*` and `open_door_is_passed_*`.
  - After Step 3, mutation-check `door_interact_2_is_stopped` by setting `setCanOpenDoors(true)` unconditionally; it must fail. Ledger the result.
- [ ] **Step 3: Implement** the `rebuildGoals` door step.
- [ ] **Step 4: Run the whole suite, expect PASS.**
- [ ] **Step 5: Commit**: "Port the 1.12.2 door interaction".

### Task 3: Shelter

**Files:**
- Create: `src/main/java/noppes/npcs/ai/movement/NpcShelterGoal.java`.
- Modify: `EntityCustomNpc`:
  - Override `getWalkTargetValue(BlockPos, LevelReader)`.
  - In `rebuildGoals`, port 1.12.2 `seekShelter()` after the door step.
- Modify: `NpcReturnGoal.canUse` adds the shelter check after the base checks and before the attack branch (1.12.2 order). Update the class Javadoc: drop "The shelter checks arrive in 2c-3."
- Modify: `NpcWorldGameTests` and `NpcGameTests`:
  - Add the registers `NOON`, `MIDNIGHT` and `RAIN` (TimeOfDay 6000 plus `Weather.Type.RAIN`).
  - Register each environment once. Refactor `arenaAt` so `NpcDeathGameTests.NOON`/`MIDNIGHT` and the new registers share the same environment holders.

**Interfaces:**
- Produces:
  - `float EntityCustomNpc.getWalkTargetValue(BlockPos pos, LevelReader level)`, 1.12.2 `getBlockPathWeight`:
    - `MovementType` 2: `level.getFluidState(pos).is(FluidTags.WATER) ? 10 : 0`.
    - Otherwise `level.getPathfindingCostFromLightLevels(pos)` (light value − 0.5), plus 10 if `level.getBlockState(pos).isSolidRender()`.
  - `NpcShelterGoal(EntityCustomNpc npc, boolean night)`: flags `MOVE`.
  - `public static boolean NpcShelterGoal.blocksReturn(EntityCustomNpc npc)`.
  - Test helper `tunnel(GameTestHelper h)`: a stone tunnel along +x. The interior is 3 wide (dz −1..1) and 2 high (feet layers 0-1), from rel dx 3 to dx 10. Walls run at dz ±2, the roof at layer 2, and the back is closed at dx 11. The mouth at dx 3 is open. Interior cells 4 or more blocks deep have sky light 11 or less, so they count as dark by day.

Semantics. `pos = BlockPos.containing(npc.getX(), npc.getBoundingBox().minY, npc.getZ())`, `day = level.isBrightOutside()`, `rain = level.isRaining()`:
- **Night goal (`EntityAIMoveIndoors`) `canUse`:** false if `day && !rain`; this omits 1.12.2's `hasSkyLight` term (spec fix). False if `!level.canSeeSky(pos) && level.getRawBrightness(pos, 0) > 8`.
- **Day goal (`EntityAIFindShade`) `canUse`:** false if `!day`. False if `!level.canSeeSky(pos)`.
- **Shelter search (both):** then search. Up to 10 tries of `pos.offset(r.nextInt(20) - 10, r.nextInt(6) - 3, r.nextInt(20) - 10)`. Keep the first spot with `!canSeeSky(p) && npc.getWalkTargetValue(p) < 0`; none found → false.
- **Movement (both):**
  - `start`: `moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 1.0)`.
  - `canContinueToUse`: `!nav.isDone()`.
- **`blocksReturn`** (ruling 2: `home = BlockPos.containing(npc.getHomePoint())`):
  - `FindShelter` 0: `(!day || rain) && (canSeeSky(home) || getRawBrightness(home, 0) <= 8)`.
  - `FindShelter` 1: `day && canSeeSky(home)`.
  - Otherwise false.
- **`rebuildGoals`** (`if (!ai.isAiDisabled())`):
  - `FindShelter` 0 → `addGoal(6, new NpcShelterGoal(this, true))`.
  - `FindShelter` 1 → `if (getNavigation() instanceof GroundPathNavigation) addGoal(6, new RestrictSunGoal(this))`, then `addGoal(6, new NpcShelterGoal(this, false))`.

- [ ] **Step 1: Write the failing GameTests.** `shelterNpc(h, findShelter)` spawns an NPC at `offset(0, 0)` with that `FindShelter` value. `ReturnToStart` stays at its default (on).
  - `night_shelter_seeker_walks_under_cover` (MIDNIGHT): `tunnel(h)`, `FindShelter` 0. By tick 380, `!canSeeSky(npc.blockPosition())`.
  - `rain_shelter_seeker_walks_under_cover` (RAIN): same, at rainy noon.
  - `day_shelter_seeker_finds_shade` (NOON): `tunnel(h)`, `FindShelter` 1. By tick 380 the NPC is under cover and `npc.getWalkTargetValue(npc.blockPosition()) < 0`.
  - `day_shelter_npc_avoids_sunlit_path` (NOON): `tunnel(h)`. A path NPC with home at rel feet (8, 0, 0), deep inside, and point 1 at (−4, 0, 0) out in the sun. It has `FindShelter` 1, `MovingPause` off and `ReturnToStart` off. From tick 40 to 380 it never stands where `canSeeSky` holds.
  - `night_shelter_npc_does_not_return_to_exposed_home` (MIDNIGHT): `FindShelter` 0, no structure, displaced 4 blocks. The return goal never runs over 100 ticks.
  - `night_shelter_npc_returns_by_day` (NOON): `FindShelter` 0, displaced 4 blocks. The NPC walks home (`isVeryNearAssignedPlace`), and its shelter goal never runs.
  - `no_shelter_in_reach_stays` (MIDNIGHT): `FindShelter` 0 at home, no structure. Over ticks 20-200 the NPC stays within 0.5 of home.
  - `ai_disabled_npc_seeks_no_shelter` (MIDNIGHT): `tunnel(h)`, `FindShelter` 0, `AIDisabled`. No `NpcShelterGoal` is among the available goals, and the NPC stays within 0.5 of home over 200 ticks.
- [ ] **Step 2: Run, expect FAIL.**
  - These fail: the walks-under-cover/finds-shade tests (no goal), `day_shelter_npc_avoids_sunlit_path` (it walks out) and `night_shelter_npc_does_not_return_to_exposed_home` (it returns).
  - The other three are guards.
  - After Step 3, mutation-check the 1.12.2 `hasSkyLight` term: with `|| level.dimensionType().hasSkyLight()` added to the night `canUse`, `night_shelter_seeker_walks_under_cover` must fail. Ledger the result.
- [ ] **Step 3: Implement** `getWalkTargetValue`, `NpcShelterGoal`, the `rebuildGoals` step and the `NpcReturnGoal` check.
- [ ] **Step 4: Run the whole suite, expect PASS.** The 2c-2 wander tests must stay green with the new walk-target value.
- [ ] **Step 5: Commit**: "Port the 1.12.2 shelter goals".

### Task 4: Mounts

**Files:**
- Modify: `EntityCustomNpc`:
  - Add the `getControllingPassenger()` override.
  - Dismount where the killed state is entered (`aiStep`, the `DATA_KILLED, true` branch).
- Modify: `NpcWorldGameTests`.

**Interfaces:**
- Consumes: `NpcDeathGameTests.kill(h, npc)`, `NpcCombatGameTests.npc(h, dx, dz)`, `TestPlayer.spawn`.
- Produces: `@Nullable LivingEntity getControllingPassenger()`, returning `ai != null && ai.isMountControl() ? super.getControllingPassenger() : null`. Vanilla `Mob` returns a `Mob` first passenger only, never a player.

Semantics:
- When the NPC enters the killed state: `ejectPassengers(); stopRiding();` (1.12.2 `setDead`). This closes the 2b-3 ruling "a killed body stays mounted".

- [ ] **Step 1: Write the failing GameTests.** Mount with `rider.startRiding(mount, true, false)` at tick 2. The rider is a default NPC; the riding checks from 2c-1/2c-2 keep its own moving goals idle.
  - `mount_control_rider_steers_npc`: the mount has `MountControl` true and `ReturnToStart` off. At tick 5, call `rider.getNavigation().moveTo(target, 0, 1.0)` with target = `offset(6, 0)`. Within 200 ticks the mount is within 1.5 of the target.
  - `no_mount_control_rider_does_not_steer`: same, with `MountControl` false. Over 200 ticks the mount stays within 0.5 of its spawn, and `mount.getControllingPassenger()` is null.
  - `player_rider_never_steers`: a `TestPlayer` rides a `MountControl` NPC, and `getControllingPassenger()` is null.
  - `killed_npc_drops_rider_and_leaves_mount`: NPC A rides a NoAI pig, and NPC B rides A. A has `RespawnTime` 100. Two ticks after `kill(h, A)`: `!A.isPassenger()`, `!B.isPassenger()` and `A.getPassengers().isEmpty()`.
  - `killed_rider_releases_controlled_mount`: as the steering test, but the mount keeps `ReturnToStart` on. Once the mount is more than 4 blocks from home, `kill(h, rider)`. The mount then walks home (`isVeryNearAssignedPlace`) by tick 400.
- [ ] **Step 2: Run, expect FAIL.**
  - `no_mount_control_rider_does_not_steer` fails, because vanilla `Mob` lets any mob rider steer.
  - `killed_npc_drops_rider_and_leaves_mount` and `killed_rider_releases_controlled_mount` fail, because bodies stay mounted.
  - `mount_control_rider_steers_npc` and `player_rider_never_steers` are guards.
- [ ] **Step 3: Implement** the override and the dismount.
- [ ] **Step 4: Run the whole suite, expect PASS.**
- [ ] **Step 5: Commit**: "Port 1.12.2 MountControl and dismount on death".

### Task 5: Exit tests, porting plan

**Files:**
- Modify: `NpcWorldGameTests`, `docs/PORTING_PLAN.md`.

Exit criteria → tests:

| Criterion | Test |
|---|---|
| `DoorInteract` 1 walks through a closed door | `door_interact_1_opens_and_closes` |
| `DoorInteract` 0 breaks it | `door_interact_0_breaks_wooden_door` |
| `DoorInteract` 2 is stopped | `door_interact_2_is_stopped` |
| `CanSwim` off sinks | `can_swim_off_sinks` |
| shelter seekers end up under cover | `night_shelter_seeker_walks_under_cover`, `rain_shelter_seeker_walks_under_cover`, `day_shelter_seeker_finds_shade` |
| a killed rider is dismounted | `killed_npc_drops_rider_and_leaves_mount` |
| a `MountControl` NPC is steered by its mob rider, one without it is not | `mount_control_rider_steers_npc`, `no_mount_control_rider_does_not_steer` |

- [ ] **Step 1: Write the default-NPC acceptance test** `exit_default_npc_ignores_doors_shelter_and_riders` (MIDNIGHT). A default NPC stands inside `room(h, OAK_DOOR)`, and a default NPC rides it from tick 2. It must satisfy all of these:
  - No `DoorInteractGoal` and no `NpcShelterGoal` among its goals, and `canOpenDoors()` is false.
  - Water malus 0 and `getControllingPassenger()` null.
  - It stays within 0.5 of home over ticks 20-300, and the door stays present and closed.
- [ ] **Step 2: Run it.** It is expected to pass, since it rests on Tasks 1-4. As a mutation check, it must fail when `getControllingPassenger` is not gated. Ledger the result. Then run the whole suite.
- [ ] **Step 3: Update `docs/PORTING_PLAN.md`:**
  - Add the 2c-3 ✅ paragraph: what was ported, the user rulings, the fixed 1.12.2 bugs, the review fixes and the deferred minors.
  - Under Stage 2b, close the 2b-3 ruling "a killed body stays mounted".
  - Change "Left for 2c-3..4" to "Left for 2c-4".
  - Add to "Manual runClient checks still owed" a 2c-3 entry:
    - An NPC with `DoorInteract` 1 opens a door with the door sound, and the door swings shut behind it.
    - With 0, the crack overlay grows over 12 s with zombie door hits, then the door breaks with particles.
    - `CanSwim` NPCs bob at the surface, and with it off they sink and walk the bottom.
    - `FindShelter` 0 NPCs walk into a house at night and in rain.
    - A `FindShelter` 1 NPC stays in the shade at noon.
    - A zombie riding a `MountControl` NPC steers it smoothly, with no client jitter.
    - A player riding an NPC does not steer it.
    - A killed rider falls off.
- [ ] **Step 4: Commit**: "Finish stage 2c-3: exit test and porting plan".

### End of slice

- **Tests:** GameTests run 3 times, green each time (ledger each run's counts; the known flakes are re-run once and noted).
- **Review:**
  - One fresh Opus reviewer reads the diff from the slice base to HEAD, with this plan's Review Focus and the ledger rulings.
  - Then one fix pass for Critical/Important findings. Re-grade each finding by its effect on players first, and make each fix RED → GREEN with its own test.
  - Minors go to the ledger as deferred.
- **Docs:** update `docs/PORTING_PLAN.md`: mark 2c-3 done, and add the review fixes and deferred minors to its paragraph. The 2c-3 runClient checks are in "Manual runClient checks still owed".
- **Final report:**
  - "Rulings I made", each with its cost if wrong.
  - "Deferred minors".
  - Test counts (JUnit and GameTests).
  - That nothing was pushed.

**Executor setup:**
- The ledger lives at `.superpowers/sdd/2026-11-11-stage-2c3-doors-water-shelter-mounts/progress.md`. Its first line names this plan; the second names the spec, the executor and the base commit.
- Copy `check.sh` from `.superpowers/sdd/2026-11-10-stage-2c2-wander-moving-paths/` and set `L=.superpowers/sdd/2026-11-11-stage-2c3-doors-water-shelter-mounts`.
- `$L` in the commands above is that directory.
