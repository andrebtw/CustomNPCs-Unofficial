# Stage 2c-2: Wander and Moving Paths Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `MovingState` 1 NPCs wander inside `WalkingRange` of home and meet other NPCs; `MovingState` 2 NPCs walk their `MovingPathNew` points in loop or back-and-forth order and resume after interruptions; the return goal gets its moving-type 1/2 branches.

**Architecture:** `DataAI` gains the 1.12.2 path helpers (copying getter, first point = home block, index stepping without a goal rebuild). Two new MOVE goals, `NpcMovingPathGoal` and `NpcWanderGoal`, are added at priority 10 (after the combat response, as 1.12.2 `setMoveType` came last). `NpcReturnGoal.canUse` gets the type 1 (outside the `WalkingRange` box) and type 2 (current path point ≥ `NAV_RANGE` away) branches.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11, Java 21, Parchment; JUnit 5; NeoForge GameTests.

**Spec:** `docs/superpowers/specs/2026-11-10-stage-2c-movement-design.md` (goal 6, goal 5 type 1/2 branches, slice 2c-2).

**1.12.2 sources (read-only):** `/home/andre/Documents/CustomNPCs-Unofficial` (master): `ai/movement/EntityAIWander.java`, `ai/movement/EntityAIMovingPath.java`, `ai/selector/NPCInteractSelector.java`, `entity/data/DataAI.java` (`getMovingPath`, `getCurrentMovingPath`, `incrementMovingPath`, `decreaseMovingPath`, `getDistanceSqToPathPoint`, `setMovingPath`), `ai/movement/EntityAIReturn.java` lines 83-84.

## Global Constraints

- Source of truth is the 1.12.2 repo above; never modify it. Copy code only from it (CC BY-NC 3.0) and the NeoForge MDK; no decompiled jars.
- Check APIs in `build/moddev/artifacts/neoforge-21.11.48-sources.jar` (extracted in the scratchpad `src/`), never from memory.
- NBT keys unchanged and flat: `MovingState`, `WalkingRange`, `MovingPause`, `npcInteracting`, `MovingPathNew`, `MovingPos`, `MovingPatern`, `StartPosNew`.
- Goals are rebuilt on the next tick after a data change (`rebuildGoals`); path stepping must never trigger a rebuild.
- No per-tick allocations in hot paths for idle NPCs; no goal rebuilds per tick.
- TDD: a failing GameTest or JUnit first, watched failing for the right reason. Suite before this slice: 103 JUnit + 208 GameTests; stays green; GameTests run 3x at the end.
- `set -o pipefail` in every piped command; long output to files, read the tail.
- Commit locally after each task; never push.
- GameTest arena: floor top at y 0, NPCs spawned at y 1 drop one block, the feet layer is `CENTER.below()` (rel y 0). Set NPC data at spawn (a data change rebuilds goals next tick). NoAI mobs never move. Never register `onEachTick` inside a scheduled callback.

## Proposed rulings (need the user's OK before execution)

1. **Wander targets stay inside `WalkingRange` (1.12.2 bug fix).** 1.12.2 picked a random point in a *square* of side `2 × (WalkingRange − distance from home)` around the NPC, so a wanderer could end up to about 40% past its range, and with `ReturnToStart` on the return goal then walked it all the way home. The port draws the same random points but keeps only those within `WalkingRange` of home (10 tries, else no wander this tick); the near-edge branch is unchanged. Cost if wrong: wanderers never reach the corners of the square they used to.
2. **Placed wanderers keep wandering with no player nearby (player experience).** 1.12.2 stopped starting wander legs when no player had been within 32 blocks for 5 s (vanilla idle counter). The port keeps the same check on vanilla 1.21's idle counter, which 1.21 never advances for a persistent mob, so placed NPCs keep wandering when watched from afar; natural-spawn NPCs (`SpawnCycle` 4) still freeze. Alternative: our own counter for exact 1.12.2 freezing. Cost if wrong: some path-finding for wanderers that only distant players see.
3. **Back-and-forth paths visit the far end once (1.12.2 bug fix).** 1.12.2 cycled through `2n − 1` indexes, so the last point came up twice in a row (a double pause at the far end, a single one at the start). The port cycles `2n − 2` (0,1,2,1,0,…). A `MovingPos` from an old save that falls outside the new cycle wraps to 0. Cost if wrong: the far-end pause halves.
4. **A path NPC resumes the point it was heading to after any interruption (1.12.2 bug fix).** 1.12.2 stepped `MovingPos` back only when its own continue check saw a fight or an interaction; when the return walk or a settings change cut the goal off, the NPC skipped the point. The port steps back in `stop()` whenever the point was neither reached nor given up. Cost if wrong: none visible; an unreachable point is still skipped after 3 retries.
5. **A path point counts as reached within √3 of its block centre (1.12.2 bug fix).** 1.12.2 measured to the block's corner, so the reach zone was lopsided towards −x/−z. Cost if wrong: none (the walk itself targets the centre).
6. **Meeting check: neither NPC's faction may hate the other (1.12.2 bug fix).** A shadowed variable in 1.12.2 `getNearbyNPC` compared the other NPC's faction with itself, so an NPC whose faction hated the wanderer's could still be walked up to. Killed bodies are never partners. Cost if wrong: one-sided hostile pairs no longer meet.
7. **Riding NPCs do not walk their path (spec goal 10, brought forward).** The 1.12.2 path goal had no riding check (the wander did). Cost if wrong: none.
8. **Kept as 1.12.2:** `WalkingRange` 0 means "anywhere within 32 blocks of where the NPC stands" for the wander, and with `ReturnToStart` on the return goal then walks it home after every leg. AIDisabled NPCs still wander and walk paths (as 2c-1 ruling 3). After a reload the NPC moves on to the point after the saved `MovingPos`. The 1.12.2 "... ... ..." meeting line is a stage 3/4 non-goal.

## Review Focus

1. A path with 0 or 1 points, or a `MovingPos` out of range from an old save: no crash, no movement for < 2 points, the index wraps. (Task 1 JUnit.)
2. An unreachable path point (walled in): skipped after 3 retries, the NPC goes on to the next point and never freezes. (Task 2 `path_skips_unreachable_point`.)
3. The meeting partner is killed, starts fighting, or the walker is right-clicked mid-approach: the walk stops cleanly with no interaction. (Task 3 `meeting_partner_killed_mid_approach`.)
4. A settings change mid-walk (goal rebuild) resumes the same point. (Task 2 `path_resumes_after_goal_rebuild`.)
5. Existing tests that used `MovingState` 1 only to make an NPC count as "walking" now see it actually wander. (Task 3 changes the `walker()` helper to `MovingState` 2 with no path: walking, but still.)

---

### Task 1: DataAI path helpers

**Files:**
- Modify: `src/main/java/noppes/npcs/entity/data/DataAI.java`
- Test: `src/test/java/noppes/npcs/entity/data/DataAITest.java` (new tests; the round-trip test's path assertion changes, see Step 1)

**Interfaces:**
- Produces:
  - `List<int[]> getMovingPath()`: a fresh list of cloned arrays.
  - `int getMovingPathSize()`: no allocation.
  - `void incrementMovingPath()`, `void decreaseMovingPath()`: no `onChange`.
  - `@Nullable int[] getCurrentMovingPath()`: a clone; unchanged signature.
  - `double distanceSqToPathPoint(double x, double y, double z)`: to the current point's block centre (x+0.5, y, z+0.5); 0 for an empty path; no allocation.
  - Invariant: when `startPos` is set, point 0 is the start block. `setStartPos` replaces point 0, or adds it to an empty path. `setMovingPath` sets `startPos` from a non-empty path's point 0.

- [ ] **Step 1: Write the failing tests** in `DataAITest`:
  - `getMovingPathReturnsCopies`: mutate `getMovingPath().get(1)[0]` and `add` to the list (catch `UnsupportedOperationException` or ignore); a second `getMovingPath()` is unchanged.
  - `firstPointIsStartPos`: `setMovingPath([a,b])` then `setStartPos(s)` → `[s,b]`; `setStartPos(s)` on an empty path → `[s]`; `setMovingPath([a,b])` sets `getStartPos()` to `a`.
  - `loopPatternSteps`: n=3, pattern 0, from pos 0, `increment` then `getCurrentMovingPath` gives points 1,2,0,1.
  - `backAndForthVisitsFarEndOnce`: n=3, pattern 1 gives points 1,2,1,0,1,2; n=2 gives 1,0,1,0.
  - `decreaseUndoesIncrement`: for both patterns and n=2..4, for each in-cycle pos, `increment` then `decrease` returns `getMovingPos()` to pos.
  - `singlePointStaysAtZero`: n=1, `increment`/`decrease` keep pos 0.
  - `outOfRangeMovingPosWraps`: n=3, `setMovingPos(99)`: `getCurrentMovingPath()` is a path point; after `increment`, pos is in [0, cycle).
  - `steppingDoesNotRebuild`: an `onChange` counter is unchanged by `increment`/`decrease`.
  - `distanceIsToBlockCentre`: point (10,64,10) gives `distanceSqToPathPoint(10.5,64,10.5)` == 0.
  - Change `fullRoundTrip`'s path assertion to `[{7,8,9},{4,5,6}]` (point 0 becomes `StartPosNew`, as 1.12.2 `getMovingPath`).

- [ ] **Step 2: Run, expect FAIL**: `./gradlew test --tests '*DataAITest*' > $WS/t1.log 2>&1; tail -40 $WS/t1.log`. Expected: compile errors for the missing methods. After stubbing the signatures, the assertions fail.

- [ ] **Step 3: Implement** in `DataAI`. Back-and-forth cycle = `2n − 2` (n ≥ 2): index `i < n` → point i, else point `2n − 2 − i`. Loop cycle = n. Normalize with `Math.floorMod(pos, cycle)` in `getCurrentMovingPath`, `increment` and `decrease`. Increment and decrease write `movingPos` directly, without `onChange`.

- [ ] **Step 4: Run, expect PASS** (same command; all DataAITest green), then the full JUnit suite: `./gradlew test > $WS/t1-all.log 2>&1; tail -20 $WS/t1-all.log`.

- [ ] **Step 5: Commit** `DataAI.java`, `DataAITest.java`: "Port the 1.12.2 moving-path helpers".

### Task 2: Moving path goal

**Files:**
- Create: `src/main/java/noppes/npcs/ai/movement/NpcMovingPathGoal.java`
- Modify: `src/main/java/noppes/npcs/entity/EntityCustomNpc.java` (`rebuildGoals`: `if (ai.getMovingType() == 2) goalSelector.addGoal(10, new NpcMovingPathGoal(this))`; keep a `movingGoal` field for tests)
- Modify: `src/main/java/noppes/npcs/gametest/NpcMovementGameTests.java`, `NpcGameTests.java` (a `LONG` DeferredRegister in `NpcMovementGameTests`: the arena, `maxTicks` 1500, registered like `NOON`)

**Interfaces:**
- Consumes: Task 1 helpers.
- Produces: `NpcMovingPathGoal(EntityCustomNpc)`, flags `MOVE`, `public static final int MAX_RETRIES = 3`. Test helpers: `pathNpc(h, int pattern, BlockPos... relFeet)` (point 0 is the spawn block; MovingPause off); `Goal EntityCustomNpc.getMovingGoal()`.

Goal semantics (1.12.2 `EntityAIMovingPath` plus rulings 4, 5, 7):
- `canUse`: false if passenger, attacking with OnAttack ≠ 3, interacting, (`MovingPause` and `random.nextInt(40) != 0`), navigation not done, or `getMovingPathSize() < 2`. Otherwise `incrementMovingPath()`, take `getCurrentMovingPath()`, retries = 0, `done = false`.
- `start`: `moveTo(x + 0.5, y, z + 0.5, 1.0)`.
- `canContinueToUse`: false when attacking (OnAttack ≠ 3) or interacting. True while navigating. When the navigation is done: reached if within √3 of the block centre (`distanceSqToPathPoint < 3`, `done = true`, false). Otherwise re-issue the move while `retries++ < 3`. Then `done = true`, false.
- `stop`: `if (!done) ai.decreaseMovingPath()`.

- [ ] **Step 1: Write the failing GameTests** (triangle points so no leg passes another point; record a visit when within 1.2 blocks horizontally of a point's centre, deduplicating repeats):
  - `path_loop_visits_points_in_order` (LONG): points offset (-4,0) home, (0,4), (4,0), pattern 0. Visits start `0,1,2,0,1`.
  - `path_back_and_forth_reverses` (LONG): same points, pattern 1. Visits start `0,1,2,1,0`.
  - `path_with_one_point_stays` : `MovingState` 2, empty path. After 60 ticks the NPC is within 0.5 of home and `getMovingGoal()` never ran.
  - `path_skips_unreachable_point` (LONG): point 1 inside a 5×5 ring of stone two blocks high; point 2 elsewhere. The NPC reaches point 2 and is never within 1.5 of point 1.
  - `path_resumes_after_fight` (LONG): aggressive path NPC heading to point 1 (`getMovingPos() == 1`). `setTarget(dummy pig)`, 20 ticks later discard the pig. The NPC reaches point 1 with `getMovingPos() == 1` (it did not skip to point 2).
  - `path_resumes_after_right_click` (LONG): mid-leg `click(npc, player)`, then teleport the player 20 blocks away. The NPC stops (`isInteracting`), then reaches the same point.
  - `path_on_attack_3_keeps_walking`: OnAttack 3 NPC with a target keeps the path goal running and reaches point 1.
  - `path_resumes_after_goal_rebuild` (LONG): mid-leg toggle `ai.setCanSprint(true)`. The NPC reaches the point it was heading to.
  - `riding_npc_does_not_walk_path`: a path NPC riding a NoAI pig: the path goal never runs over 60 ticks.

- [ ] **Step 2: Run, expect FAIL**: `./gradlew runGameTestServer > $WS/t2.log 2>&1; grep -E "FAILED|failed|passed" $WS/t2.log | tail -30`. Expected: the new tests fail (no movement, or no goal). `path_with_one_point_stays` passes before the goal exists; it is a guard and must stay green.

- [ ] **Step 3: Implement** `NpcMovingPathGoal` and the `rebuildGoals` line.

- [ ] **Step 4: Run, expect PASS** for the new tests and the whole suite.

- [ ] **Step 5: Commit**: "Port the 1.12.2 moving-path goal".

### Task 3: Wander goal and NPC meetings

**Files:**
- Create: `src/main/java/noppes/npcs/ai/movement/NpcWanderGoal.java`
- Modify: `EntityCustomNpc.rebuildGoals`: `if (ai.getMovingType() == 1) goalSelector.addGoal(10, new NpcWanderGoal(this))`, stored in the same `movingGoal` field.
- Modify: `NpcMovementGameTests`: tests; `walker()` becomes `MovingState` 2 with no path (Review Focus 5).

**Interfaces:**
- Produces:
  - `NpcWanderGoal(EntityCustomNpc npc)` (1.12.2 odds) and `NpcWanderGoal(EntityCustomNpc npc, IntSupplier meetOdds)` (tests pass `() -> 1`). Meet roll: `random.nextInt(odds) == 0`, odds `MovingPause ? 6 : 16`.
  - `public static boolean canMeet(EntityCustomNpc npc, EntityCustomNpc other)`: other ≠ npc; both alive and not killed; both `stopAndInteract`; other not attacking; neither faction aggressive to the other (`Faction.isAggressiveToNpc(id, attackFactions)` both ways; ruling 6).

Goal semantics (1.12.2 `EntityAIWander` plus rulings 1 and 2):
- `canUse`: false when `getNoActionTime() >= 100`, navigation not done, interacting, passenger, or (`MovingPause` and `nextInt(80) != 0`).
  - If `npcInteracting` and the meet roll passes, pick a random `canMeet` NPC in the box `inflate(r, min(r,7), r)` (r = `WalkingRange`). If found, target `floor(other pos)` and call `other.addInteract(npc)`.
  - Otherwise use `target()`:
    - `WalkingRange ≤ 0`: `DefaultRandomPos.getPos(npc, NAV_RANGE, 7)`.
    - Else let d = (int) distance to the home point and `range = min(WalkingRange − d, NAV_RANGE)`.
    - If `range < 3`: the 1.12.2 near-edge loop (10 tries of `getPos(npc, dist, dist)`, keeping points within `WalkingRange` (int distance) of home, else the home point).
    - Else up to 10 tries of `getPos(npc, range, min(range, 7))`, keeping a point within `WalkingRange` of the home point (ruling 1). None kept: `canUse` false.
  - Null target: false.
- `start`: `moveTo(x, y, z, 1.0)`.
- `canContinueToUse`: `(partner == null || canMeet(npc, partner) && !npc.isInRange(partner, npc.getBbWidth())) && !nav.isDone() && npc.isAlive() && !npc.isInteracting()`.
- `tick`: `partner.getNavigation().stop()` while there is a partner.
- `stop`: if partner within `isInRange(partner, 3.5)`, `npc.addInteract(partner); partner.addInteract(npc)`; partner = null.
- Flying y (`MovementType` 1) waits for 2c-4.

- [ ] **Step 1: Write the failing GameTests:**
  - `wanderer_moves_away_from_home`: `MovingState` 1, `MovingPause` off, `WalkingRange` 5, ReturnToStart off. Within 200 ticks it is > 1.5 from home.
  - `wanderer_stays_within_walking_range` (LONG): same with `WalkingRange` 4, sampled every tick for 1400 ticks. The horizontal distance to home never exceeds 4 + 1.0, and the NPC moved at least once.
  - `wanderers_meet` : wanderer A with `NpcWanderGoal(a, () -> 1)` swapped in after the rebuild (tick 3), standing B 4 blocks away. B `isInteracting` first, then A stops within 3.5. Each has the other in `interactingEntities`, and A faces B within 30°.
  - `hostile_faction_npc_is_not_met`: B NoAI in the aggressive faction (hates A's); A with forced odds. Over 200 ticks A never has B as a partner.
  - `meeting_partner_killed_mid_approach`: B 8 blocks away. When B starts interacting, `NpcDeathGameTests.kill(B)`. A stops and never has B as a partner.
  - `riding_npc_does_not_wander`: wanderer on a NoAI pig; the wander goal never runs.
  - `natural_spawn_wanderer_idles_without_players` (ruling 2): a `SpawnCycle` 4 wanderer, pause off. After tick 120 the wander goal never starts. A placed wanderer beside it still starts one after tick 120.
- [ ] **Step 2: Run, expect FAIL** (no wander goal). Check that `wanderer_stays_within_walking_range` fails for the square-range reason, by temporarily removing the ruling-1 filter once the goal exists, and log the result in the ledger.
- [ ] **Step 3: Implement** `NpcWanderGoal`, the `rebuildGoals` line and the `walker()` change.
- [ ] **Step 4: Run the whole suite, expect PASS**; the 2c-1 shove/jump tests still pass with the new `walker()`.
- [ ] **Step 5: Commit**: "Port the 1.12.2 wander goal and NPC meetings".

### Task 4: Return branches, exit tests, porting plan

**Files:**
- Modify: `src/main/java/noppes/npcs/ai/movement/NpcReturnGoal.java` (`canUse` after the dimension check):
  - type 2: `ai.distanceSqToPathPoint(x, y, z) >= NAV_RANGE²`.
  - type 1: outside the horizontal box `|dx| ≤ WalkingRange && |dz| ≤ WalkingRange` around the home point.
  - type 0: as now.
  - Class Javadoc updated.
- Modify: `NpcMovementGameTests`, `docs/PORTING_PLAN.md`.

- [ ] **Step 1: Write the failing GameTests:**
  - `wanderer_outside_range_walks_home`: `MovingState` 1, `WalkingRange` 3, ReturnToStart on, pause on. Displaced to (9,0): the return goal runs and the NPC ends `isVeryNearAssignedPlace`.
  - `wanderer_inside_range_is_not_pulled_home`: `WalkingRange` 6, displaced to (3,0); the return goal never runs over 80 ticks. Guard: passes before the change.
  - `path_npc_far_from_its_point_returns` (LONG): path home (-14,-14), point 1 (-12,-14), heading to point 1. Navigation stopped and the NPC teleported to (14,14), about 38 blocks away. The return goal runs and the NPC gets within 2 of home.
  - `exit_wanderers_meet_and_stay_in_range` (LONG, real odds): two default-pause wanderers 3 apart, `WalkingRange` 6, ReturnToStart on. They end up interacting with each other, and neither leaves its range by more than 1.0 meanwhile.
  - `exit_path_npc_patrols_and_resumes_after_fight` (LONG): back-and-forth over 3 points. A fight during the leg to point 2 is ended by discarding the pig. The visits are `0,1,2,1,0`, with point 2 reached after the fight.
- [ ] **Step 2: Run, expect FAIL** for the first and third (no type 1/2 branch).
- [ ] **Step 3: Implement** the branches.
- [ ] **Step 4: Run the whole suite, expect PASS.**
- [ ] **Step 5: Update `docs/PORTING_PLAN.md`:**
  - 2c-2 ✅ paragraph.
  - Close the 2b-1 deferred `getMovingPath` minor.
  - 2c-2 runClient checks under "Manual runClient checks still owed":
    - a wanderer in a village stays inside its range;
    - two NPCs meet and face each other;
    - a patrol over the pather points loops or reverses;
    - right-click mid-patrol, then it resumes.
- [ ] **Step 6: Commit**: "Finish stage 2c-2: return branches, exit tests and porting plan".

### End of slice
- GameTests 3x.
- One fresh Opus reviewer on the diff, with this Review Focus and the ledger rulings.
- One fix pass for Critical/Important.
- Minors deferred to the ledger.
- Final report.
