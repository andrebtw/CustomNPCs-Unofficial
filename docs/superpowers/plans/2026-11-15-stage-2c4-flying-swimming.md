# Stage 2c-4: Flying and Swimming NPCs Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `MovementType` 1 NPCs fly (no gravity, no fall damage, wander up to 0.75 × `WalkingRange` above home, return home), `MovementType` 2 NPCs swim (water-bound navigation, breathe underwater, not pushed by water, sink at 0.15 a tick out of water), and changing the type at runtime swaps the navigation and move control.

**Architecture:** `rebuildGoals` gains the 1.12.2 navigation step: when the movement type's navigation kind differs from the current one, it stops the old navigation and installs a new one plus its move control (ground: `GroundPathNavigation` + vanilla `MoveControl`; flying: `NpcFlyingNavigation` + `NpcFlyingMoveControl`; swimming: `WaterBoundPathNavigation` + `NpcFlyingMoveControl`). The water goal and the water malus rule become ground-only. A `travel` override ports 1.12.2 `EntityNPCFlying.travel` for types 1 and 2, and fall handling is skipped while `canFly()`. The wander goal replaces the target height for flyers.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment; JUnit 5; NeoForge GameTests.

**Spec:** `docs/superpowers/specs/2026-11-10-stage-2c-movement-design.md` (goal 9; slice 2c-4 exit).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial` (master):
- `entity/EntityNPCFlying.java` (all of it: `canFly`, `fall`, `isOnLadder`, `travel`, `updateFallState`).
- `ai/FlyingMoveHelper.java` (all of it).
- `entity/EntityNPCInterface.java`: `updateTasks` (2133-2158, the navigator swap), `doorInteractType` (733), `seekShelter` (1799), `canBreatheUnderwater` (678), `isPushedByWater` (1102), `decreaseAirSupply` (721), `getBlockPathWeight` (793), `calculateStartYPos` (631).
- `ai/movement/EntityAIWander.java` line 130 (the flying height).

## Global Constraints

- **Sources:**
  - The 1.12.2 repo above is the source of truth; never modify it. Read its `origin/1.20.1` branch only to map names.
  - Copy code only from that repo (CC BY-NC 3.0) and the NeoForge MDK. No decompiled jars, no CannibalVox code.
- **APIs:** check them in `build/moddev/artifacts/neoforge-21.11.48-sources.jar`, extracted into the scratchpad `src/` (extract again if missing), never from memory. `Mob.navigation` and `Mob.moveControl` are protected, non-final fields.
- **NBT keys:** unchanged and flat: `MovementType` (0 ground, 1 flying, 2 swimming; already loads, saves and clamps to 0..2 since 2b-1). No new keys. Never call `setNoGravity`: it saves as the vanilla `NoGravity` key and would outlive a switch back to ground.
- **Goals:**
  - Goals are rebuilt on the next tick after a data change (`rebuildGoals`). The navigation is replaced **only when its kind changes** (2c-3 relies on it outliving other rebuilds). Navigation settings a rebuild depends on (`setRequiredPathLength(NAV_RANGE)`, door flag, float flag) are set on every rebuild.
  - The rebuild touches the NPC's own `navigation` field, never `getNavigation()` (the mount's while steering, 2c-3 review fix).
  - Priorities stay: water 0, return 1, watch-closest 3, look 4, door 5, restrict-sun 6, shelter 6, sprint 7, pounce/panic 8, tactic 9, wander/path 10.
- **`canFly()`** means `ai.getMovementType() > 0`, swimmers included (1.12.2).
- **Hot paths:** no per-tick allocations for idle default NPCs; a default NPC's tick is unchanged (its `travel` goes straight to `super`).
- **TDD:**
  - A failing GameTest or JUnit test comes first, watched failing for the right reason.
  - A test that passes before the change is a guard. Prove it with a mutation check and ledger the result.
  - Suite before this slice: 114 JUnit + 259 GameTests. It stays green. Known pre-existing flakes (not ours): `spawn_cycle_day_respawns_by_day`, `exit_kill_loot_xp_respawn`, `standing_body_random_look_turns_head`.
- **Shell:** `set -o pipefail` in every piped command. Send long output to files and read the tail.
- **Commits:** commit locally after each task; never push.
- **GameTest rules:**
  - Arena: `empty_33x33`, 6 blocks tall; the floor top is at y 0; the air above the structure is free to fly in. The feet layer is `CENTER.below()` (rel y 0). `npcAtY(h, y)` places an NPC with its feet at rel y.
  - Set NPC data at spawn. `GameTestHelper.spawn` makes mobs persistent. Never register `onEachTick` inside a scheduled callback.
  - New tests go in a new `src/main/java/noppes/npcs/gametest/NpcFlightGameTests.java` with registers `FUNCTIONS` (arena, 400 ticks) and `LONG` (arena, `NpcMovementGameTests.LONG_TICKS`), registered in `NpcGameTests.registerInstances`.

## Proposed rulings (need the user's OK before execution)

1. **The navigation is swapped only when the movement type's kind changes** (port mechanics). 1.12.2 built a new navigator on every `updateTasks`, which dropped the current path on any settings change. Cost if wrong: none (a path in progress now survives unrelated changes, as it already does for ground NPCs since 2c-3).
2. **Flying random targets: the flying navigation counts any non-solid block as a stable destination** (port mechanics). Vanilla `FlyingPathNavigation.isStableDestination` wants a block you can stand *on* at the target, so `DefaultRandomPos` never finds a flying target; 1.12.2's random search had no such test. `NpcFlyingNavigation` overrides it with `!level.getBlockState(pos).isSolidRender()`. Cost if wrong: none (the wander overwrites the height anyway).
3. **`canBreatheUnderwater` = swimmer or `CanDrown` off** (merge). 1.12.2 had two mechanisms (`canBreatheUnderwater` for swimmers, `decreaseAirSupply` for `CanDrown`); the port already folded `CanDrown` into `canBreatheUnderwater`. Cost if wrong: none.
4. **Water malus:** swimmers get water malus 0 (vanilla `WaterAnimal` does the same; their navigation only paths through water). Ground **and flying** NPCs keep the 2c-3 `AvoidsWater` rule. 1.12.2 only applied `AvoidsWater` while the navigator was a ground one, so a flyer kept whatever was set last. Cost if wrong: a flyer with `AvoidsWater` off may fly through water instead of over it.
5. **Kept as 1.12.2 (no change asked):**
   - **No NPC climbs ladders or vines**, ground NPCs included (1.12.2 `EntityNPCFlying.isOnLadder` returned false for every NPC). This changes ground NPCs: vanilla lets them climb a ladder they press against.
   - **Flyers ignore the speed modifier** (1.12.2 `FlyingMoveHelper` read only `MOVEMENT_SPEED`): returning at ×2, sprinting and panicking fly at the normal pace. The `FLYING_SPEED` attribute 1.12.2 registered was never read by NPCs and is not ported.
   - **Swimmers also take no fall damage** and do not trample farmland (`canFly()` covers type 2).
   - **A flyer's home is on the ground** under its start block (the collision scan); returning flyers land on it. A swimmer's home is the pool floor (already in 2c-1).
   - **`WalkingRange` 0 flyers wander at home height** (`0.75 × 0`).
   - **Flyers and swimmers get no water goal, no door goal and no restrict-sun goal**; they keep the shelter goal (a swimmer's walk-target values are 0/10, so it never finds a dark spot).
   - **A swimmer out of water** sinks at a constant 0.15 a tick and stays put on land (its navigation cannot leave water).
   - Not ported: 1.12.2 `isAirBorne` bookkeeping (no 1.21 equivalent with an effect).

## Review Focus

1. **Type switched mid-walk:** the old navigation is stopped, the running path goal re-plans on the new navigation, and the NPC keeps walking its path. Covered by Task 5 `type_switch_mid_walk_keeps_walking`.
2. **Swimmer placed on dry land:** no damage, no wandering off, no exceptions; it settles on the floor. Covered by Task 3 `swimmer_on_land_stays_put`.
3. **Flyer under a low ceiling:** wander heights above the ceiling must not push it into blocks or hurt it. Covered by Task 4 `flying_wanderer_under_low_ceiling_is_unharmed`.
4. **Flyer loaded from a save:** it must not drop during the tick(s) before the first rebuild, and gets its flying navigation. Covered by Task 2 `flying_npc_loaded_keeps_hovering`.
5. **A flyer fighting a target on the ground:** the tactic goals use the navigation; the flyer must reach and hit the target. Covered by Task 4 `flying_npc_hits_ground_target`. Known risk: if it fails because a tactic goal assumes ground movement, stop, ledger what you saw and ask; combat is 2b's behaviour.

---

### Task 1: Navigation swap, goal gating, breathing

**Files:**
- Create: `src/main/java/noppes/npcs/ai/control/NpcFlyingNavigation.java`, `src/main/java/noppes/npcs/ai/control/NpcFlyingMoveControl.java`.
- Create: `src/test/java/noppes/npcs/ai/control/NpcFlyingMoveControlTest.java`.
- Create: `src/main/java/noppes/npcs/gametest/NpcFlightGameTests.java`; modify `NpcGameTests.registerInstances` to register its two registers.
- Modify: `src/main/java/noppes/npcs/entity/EntityCustomNpc.java` (`rebuildGoals`, `canBreatheUnderwater`, `isPushedByFluid`, new `canFly`).

**Interfaces:**
- Produces:
  - `NpcFlyingNavigation extends FlyingPathNavigation`, constructor `(Mob mob, Level level)`, overrides `isStableDestination(BlockPos)` (ruling 2).
  - `NpcFlyingMoveControl extends MoveControl`, constructor `(Mob mob)`, plus `static double impulse(double distance, double moveSpeed)`.
  - `EntityCustomNpc.canFly()`: `ai != null && ai.getMovementType() > 0`.
  - Test helpers in `NpcFlightGameTests`: `flyer(GameTestHelper h, double relY)` (an `npcAtY` NPC with `MovementType` 1 and `ReturnToStart` off) and `lake(GameTestHelper h)` (water source blocks at feet layers 0-2 for |dx|, |dz| ≤ 4, stone walls at |dx| or |dz| = 5 up to layer 2).

Semantics:
- `NpcFlyingMoveControl.tick()` ports 1.12.2 `FlyingMoveHelper.onUpdateMoveHelper` (keep a `courseChangeCooldown` starting at 0):
  ```
  if operation == MOVE_TO && courseChangeCooldown-- <= 0:
      courseChangeCooldown = 4
      d = (wantedX - x, wantedY - y, wantedZ - z); dist = |d|
      if dist > 0.5 && pathIsClear(dist):        // move the bounding box dist-1 steps of d/dist; level().noCollision(mob, box) at each
          speed = impulse(dist, mob.getAttributeValue(MOVEMENT_SPEED))
          mob.setDeltaMovement(mob.getDeltaMovement().add(d / dist * speed))
          yaw = -atan2(motion.x, motion.z) in degrees; mob.setYRot(yaw); mob.yBodyRot = yaw
      else: operation = WAIT
  ```
  It never sets `xxa`/`zza`/`yya` and ignores `speedModifier` (ruling 5).
- `impulse`: `moveSpeed / 2.5`, capped to `0.1` when `distance < 3.0 && moveSpeed / 2.5 > 0.1`.
- `rebuildGoals`, before the water goal (1.12.2 `updateTasks` order):
  - Kind wanted: 0 ground, 1 flying, 2 swimming. If the current `navigation` is not of that kind (`NpcFlyingNavigation` / `WaterBoundPathNavigation` / `GroundPathNavigation`), call `navigation.stop()`, then assign `navigation` and `moveControl` (ground: `new GroundPathNavigation(this, level())` + `new MoveControl(this)`; flying: `new NpcFlyingNavigation(this, level())` + `new NpcFlyingMoveControl(this)`; swimming: `new WaterBoundPathNavigation(this, level())` + `new NpcFlyingMoveControl(this)`).
  - `NpcWaterNavGoal` only for type 0. Water malus: 0 for type 2, else the 2c-3 `AvoidsWater` rule (ruling 4).
  - `addDoorGoal` and `RestrictSunGoal` already need a `GroundPathNavigation`; with the swap first they skip flyers and swimmers. Keep `setRequiredPathLength(NAV_RANGE)` on every rebuild.
- `canBreatheUnderwater()`: `ai.getMovementType() == 2 || !stats.canDrown()` (null-safe as today). `isPushedByFluid()`: false for type 2, else `super`.

- [ ] **Step 1: Write the failing tests.**
  - JUnit `NpcFlyingMoveControlTest`: `impulse(10, 0.25) == 0.1`; `impulse(10, 0.5) == 0.2`; `impulse(2, 0.5) == 0.1`; `impulse(2, 0.2) == 0.08` (tolerance 1e-9).
  - GameTest `movement_type_swaps_navigation`: a default NPC at tick 3 has a `GroundPathNavigation` and `getMoveControl().getClass() == MoveControl.class`. Set `MovementType` 1: by tick 6, `NpcFlyingNavigation` + `NpcFlyingMoveControl`. Set 2: `WaterBoundPathNavigation` + `NpcFlyingMoveControl`. Set 0: ground + `MoveControl` again. The ground and flying navigations each reach a point 20 blocks away (`createPath` non-null and `canReach()`, the flyer from rel y 3).
  - GameTest `navigation_survives_unrelated_rebuild`: a flyer; record `getNavigation()` at tick 4; set `WalkingRange` 7; at tick 8 it is the same instance (`==`).
  - GameTest `flyer_and_swimmer_get_no_ground_goals`: `MovementType` 1 with `DoorInteract` 1 and `FindShelter` 1: no `NpcWaterNavGoal`, `OpenDoorGoal` or `RestrictSunGoal`, one `NpcShelterGoal`. Same for type 2.
  - GameTest `swimmer_breathes_and_ignores_currents`: type 2 with `CanDrown` true: `canBreatheUnderwater()` true, `isPushedByFluid()` false, water malus 0 even with `AvoidsWater` true. Type 0 with `CanDrown` true: false, true, `PathType.WATER.getMalus()`.
- [ ] **Step 2: Run, expect FAIL** (`./gradlew test` for the JUnit: missing class; `$L/check.sh` for the GameTests: ground navigation for every type, water goal present, breathing false).
- [ ] **Step 3: Implement** the two classes and the entity changes.
- [ ] **Step 4: Run the whole suite** (`$L/check.sh`), expect PASS.
- [ ] **Step 5: Commit**: "Swap the NPC navigation by 1.12.2 MovementType".

### Task 2: Flying and swimming travel, no fall damage, no climbing

**Files:**
- Modify: `EntityCustomNpc` (`travel`, `checkFallDamage`, `causeFallDamage`, `onClimbable`).
- Modify: `NpcFlightGameTests`.

**Interfaces:**
- Consumes: `canFly()`, `flyer(h, relY)` (Task 1); `NpcGameTests.loadNpc(h, tag)`; `NpcWorldGameTests.npcAtY`.

Semantics:
- `travel(Vec3 input)` ports 1.12.2 `EntityNPCFlying.travel`. When `!canFly()`, call `super.travel(input)`. Otherwise:
  ```
  if type == 2 && !isInWater(): setDeltaMovement(dx, -0.15, dz)
  if type == 1 && isInWater(): moveRelative(0.02, input); move(SELF, delta); delta *= 0.8
  else if isInLava():          moveRelative(0.02, input); move(SELF, delta); delta *= 0.5
  else:
      f = onGround() ? friction(block below, as vanilla travelInAir) * 0.91 : 0.91
      moveRelative(onGround() ? 0.1 * 0.16277136 / (f*f*f) : 0.02, input); move(SELF, delta); delta *= f
  ```
  No gravity is applied anywhere. A swimmer in water takes the last branch (1.12.2 order). The limb-swing lines are client animation: skip them (`calculateEntityAnimation` already runs on the client).
- `checkFallDamage(...)`: when `canFly()`, `resetFallDistance()` and return without `super` (1.12.2 skipped `updateFallState`). `causeFallDamage`: false when `canFly()`, before the existing `NoFallDamage` check.
- `onClimbable()`: always false (ruling 5).

- [ ] **Step 1: Write the failing GameTests.**
  - `flyer_hovers`: `flyer(h, 4)`. Over ticks 20-200 its feet stay ≥ rel y 3.5.
  - `swimmer_sinks_slowly_out_of_water`: type 2, `ReturnToStart` off, at `npcAtY(h, 4)`. Between ticks 5 and 10 its y drops by 0.75 ± 0.05; it is on the floor (feet ≤ rel 0.1) by tick 40.
  - `flyer_takes_no_fall_damage`: `flyer(h, 12)` and a ground control NPC (`npcAtY(h, 12)` at dx 4, `ReturnToStart` off). Every tick until each is `onGround()`, set its delta y to -1.5. At tick 60: the flyer has full health and `fallDistance == 0`; the control is hurt.
  - `flying_npc_loaded_keeps_hovering`: load a tag with `MovementType` 1 and `ReturnToStart` false through `NpcGameTests.loadNpc`, feet at rel y 4 before its first tick. Over ticks 1-60 the feet stay ≥ rel 3.5; from tick 3 its navigation is an `NpcFlyingNavigation`.
  - `flyer_flies_to_mid_air_point` (LONG): `pathNpc(h, 0, feet(4, 0).above(3))` with `MovementType` 1, `ReturnToStart` off. Within 300 ticks its position is within 1.5 of `centre(h, feet(4, 0).above(3))`.
  - `npc_does_not_climb_ladder`: a default path NPC (`ReturnToStart` off) walking east to a stone column 4 high at feet (3, 0), with ladders (`FACING` WEST) at feet (2, 0) layers 0-3; point 1 is on top of the column at feet (3, 0).above(4). Through tick 300 its feet stay below rel y 1.5.
- [ ] **Step 2: Run, expect FAIL** (flyers fall under gravity; the swimmer falls at gravity speed; the flyer is hurt; the ladder is climbed).
- [ ] **Step 3: Implement** the four overrides.
- [ ] **Step 4: Run the whole suite**, expect PASS.
- [ ] **Step 5: Commit**: "Port 1.12.2 flying and swimming travel".

### Task 3: Swimming behaviour

**Files:**
- Modify: `NpcFlightGameTests` (tests only, unless one fails for a reason this plan does not foresee; then ledger it and ask).

**Interfaces:**
- Consumes: `lake(h)` (Task 1); `pathNpc`, `feet`, `centre` (`NpcMovementGameTests`).

- [ ] **Step 1: Write the GameTests.**
  - `swimmer_breathes_underwater` (LONG): in `lake(h)`, a type 2 standing NPC at the bottom (feet rel y 0) and a type 0 NPC with `CanSwim` false at dx 3. At tick 400: the swimmer's air supply is at max and its health is full; the ground NPC's air supply is below max.
  - `swimmer_swims_to_point_in_water` (LONG): in `lake(h)`, `pathNpc(h, 0, feet(3, 3).above(1))` with type 2, `ReturnToStart` off, spawned at feet (-3, -3).above(1). Within 400 ticks it is within 1.5 of `centre(h, feet(3, 3).above(1))`.
  - `swimmer_wanderer_stays_in_water` (LONG): in `lake(h)`, type 2, `MovingState` 1, `WalkingRange` 4, spawned at feet (0, 0).above(1). Every 20 ticks from tick 40 to 1400, `isInWater()` holds; its horizontal position moves more than 1 block from spawn at least once.
  - `swimmer_on_land_stays_put`: type 2 default NPC on the dry floor. Over ticks 20-300: health full, within 0.5 horizontally of its spawn, feet ≤ rel 0.1.
- [ ] **Step 2: Run them.** They rest on Tasks 1-2, so they may pass at once. Mutation-check the passing ones: `canBreatheUnderwater` without the type-2 clause must fail `swimmer_breathes_underwater`, and a ground navigation for type 2 must fail `swimmer_wanderer_stays_in_water`. Ledger the results.
- [ ] **Step 3: Run the whole suite**, expect PASS.
- [ ] **Step 4: Commit**: "Test 1.12.2 swimming NPCs".

### Task 4: Flying wander height, return, combat

**Files:**
- Modify: `src/main/java/noppes/npcs/ai/movement/NpcWanderGoal.java` (`canUse`, at the "flying NPCs pick a height in 2c-4" comment).
- Create: `src/test/java/noppes/npcs/ai/movement/NpcWanderGoalTest.java`.
- Modify: `NpcFlightGameTests`.

**Interfaces:**
- Produces: `static double NpcWanderGoal.flyingY(double homeY, float roll, int walkingRange)`: `homeY + roll * 0.75 * walkingRange`.

Semantics: for a random target (not a meeting partner) and `MovementType` 1, `y = flyingY(npc.getStartYPos(), npc.getRandom().nextFloat(), ai.getWalkingRange())`.

- [ ] **Step 1: Write the failing tests.**
  - JUnit `NpcWanderGoalTest`: `flyingY(64, 0f, 8) == 64`; `flyingY(64, 0.5f, 8) == 67`; `flyingY(64, 1f, 0) == 64`.
  - GameTest `flying_wanderer_stays_aloft_within_range` (LONG): type 1, `MovingState` 1, `WalkingRange` 6, spawned on the floor. Over ticks 40-1400: horizontal distance to home ≤ 7; feet ≤ home Y + 4.5 + 1.5; full health throughout; its feet rise ≥ home Y + 1.5 at least once.
  - GameTest `flying_wanderer_under_low_ceiling_is_unharmed` (LONG): stone ceiling at feet layer 3 over |dx|, |dz| ≤ 7 (built at tick 0); type 1, `MovingState` 1, `WalkingRange` 8. Over ticks 40-1400: full health, `!isInWall()`, feet < rel y 3.
  - GameTest `flying_npc_returns_home`: a type 1 standing NPC (default `ReturnToStart`) spawned on the floor; at tick 10 teleport it to dx 6, rel y 3. Within 300 ticks `isVeryNearAssignedPlace()` holds, and it still holds 40 ticks later.
  - GameTest `flying_npc_hits_ground_target`: an aggressive type 1 NPC (`NpcCombatGameTests.aggressive`) at `npcAtY` rel y 4 and a pig on the floor at dx 4 as its target. Within 300 ticks the pig is hurt.
- [ ] **Step 2: Run, expect FAIL:** the JUnit (no method) and `flying_wanderer_stays_aloft_within_range` (it never rises). The return, ceiling and combat tests may pass at once (guards); mutation-check `flying_npc_returns_home` by swapping back to a ground navigation for type 1 and ledger it. For `flying_npc_hits_ground_target`, see Review Focus 5.
- [ ] **Step 3: Implement** `flyingY` and its use.
- [ ] **Step 4: Run the whole suite**, expect PASS.
- [ ] **Step 5: Commit**: "Port the 1.12.2 flying wander height".

### Task 5: Runtime switch, exit tests, porting plan

**Files:**
- Modify: `NpcFlightGameTests`, `docs/PORTING_PLAN.md`.

Exit criteria → tests:

| Criterion | Test |
|---|---|
| a flying NPC wanders in the air without falling | `flying_wanderer_stays_aloft_within_range`, `flyer_hovers` |
| … or taking fall damage | `flyer_takes_no_fall_damage` |
| … and returns home | `flying_npc_returns_home` |
| a swimming NPC stays in water | `swimmer_wanderer_stays_in_water` |
| … and breathes there | `swimmer_breathes_underwater` |
| switching the type at runtime swaps the navigation | `movement_type_swaps_navigation`, `switching_flyer_to_ground_lands`, `type_switch_mid_walk_keeps_walking` |

- [ ] **Step 1: Write the GameTests.**
  - `switching_flyer_to_ground_lands`: `flyer(h, 4)`; at tick 40 set `MovementType` 0. By tick 80 its feet are ≤ rel 0.1 and its navigation is a `GroundPathNavigation`.
  - `type_switch_mid_walk_keeps_walking` (LONG): a ground `pathNpc(h, 0, TRIANGLE)` with `ReturnToStart` off. At tick 100 record `MovingPos` and set `MovementType` 1. `MovingPos` advances at least twice more before tick 1400.
  - `exit_default_npc_stays_grounded`: a default NPC at `npcAtY(h, 4)` (`ReturnToStart` off): on the floor by tick 20, `GroundPathNavigation` + `MoveControl`, `canBreatheUnderwater()` false, `canFly()` false. A forced dive as in `flyer_takes_no_fall_damage` from rel y 12 hurts it.
- [ ] **Step 2: Run them**, then the whole suite. Mutation-check `type_switch_mid_walk_keeps_walking`: without the `navigation.stop()` before the swap it must still pass or fail in a way you can explain. Ledger the result either way.
- [ ] **Step 3: Update `docs/PORTING_PLAN.md`:**
  - Add the 2c-4 ✅ paragraph: what was ported, the user rulings, fixed 1.12.2 bugs (if any), review fixes and deferred minors.
  - Remove "Left for 2c-4"; mark **Stage 2c ✅** and list what 2c leaves for later stages.
  - Add to "Manual runClient checks still owed" a 2c-4 entry: a flying NPC glides smoothly with no client jitter and faces where it flies; it hovers in place when idle; it lands on its home spot; a swimming NPC moves smoothly underwater and does not bob up; a swimmer on land sinks slowly to the ground; an NPC pressed against a ladder does not climb it.
- [ ] **Step 4: Commit**: "Finish stage 2c-4: exit tests and porting plan".

### End of slice

- **Tests:** GameTests run 3 times, green each time (ledger each run's counts; known flakes re-run once and noted).
- **Review:** one fresh Opus reviewer reads the diff from the slice base to HEAD with this plan's Review Focus and the ledger rulings. Then one fix pass for Critical/Important findings, re-graded by their effect on players, each fix RED → GREEN with its own test. Minors go to the ledger as deferred.
- **Docs:** `docs/PORTING_PLAN.md` gets the review fixes and deferred minors in the 2c-4 paragraph.
- **Final report:** "Rulings I made" (each with its cost if wrong), "Deferred minors", JUnit and GameTest counts, and that nothing was pushed.

**Executor setup:**
- The ledger lives at `.superpowers/sdd/2026-11-15-stage-2c4-flying-swimming/progress.md`. Its first line names this plan; the second names the spec, the executor and the base commit. Write the plan path to `plan-path` in the same directory.
- Copy `check.sh` from `.superpowers/sdd/2026-11-11-stage-2c3-doors-water-shelter-mounts/` and set `L=.superpowers/sdd/2026-11-15-stage-2c4-flying-swimming`.
- `$L` in the commands above is that directory.
