# Stage 2c-1: Standing, Home and Interaction Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A default NPC behaves like a default 1.12.2 NPC when idle: it stands on the centre of its start block, faces and looks around per `StandingState`/`Orientation`, refuses entity shoves, walks back to its home point when displaced (teleported after the give-up), stops and looks at a player who right-clicks it, is pulled back when a fight drags it past `2 × AggroRange`, and goes back to its home dimension on reset or return.

**Architecture:** The home point and home dimension live on `EntityCustomNpc` (1.12.2 `getStart*Pos`, `calculateStartYPos`, `isVeryNearAssignedPlace`, `homeDimensionId`), with the pure parts in `noppes.npcs.entity.NpcHome` (JUnit). Three goals replace the vanilla look goals and add the return: `ai/movement/NpcReturnGoal` (1.12.2 `EntityAIReturn`), `ai/target/NpcLookGoal` (`EntityAILook`), `ai/target/NpcWatchClosestGoal` (`EntityAIWatchClosest`), with the look maths in `ai/NpcLook` (JUnit). Pushes, jumps and interactions are overrides/fields on `EntityCustomNpc` (1.12.2 `isWalking`, `addVelocity`, `setJumping`, `applyEntityCollision`, `addInteract`, `isInteracting`). A synced fixed body yaw plus a `BodyRotationControl` subclass keeps the body at `Orientation` on both sides.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11 (Parchment), ModDevGradle 2.0.148, Java 21, JUnit 5, registry-based GameTests.

**Spec:** `docs/superpowers/specs/2026-11-10-stage-2c-movement-design.md` (slice 2c-1: goals 1, 2, 3, 4, 5 moving-type-0 branch + combat leash + give-up + dimensions, 11, default-NPC part of 12).

## Global Constraints

- Source of truth: `/home/andre/Documents/CustomNPCs-Unofficial` master (read-only), under `src/main/java/noppes/npcs/`: `entity/EntityNPCInterface.java` (`addInteract` 252, `addRegularEntries` 260, `addVelocity` 285, `setJumping` 292, `calculateStartYPos` 631, `getStart*Pos` 967, `isInteracting` 1052, `isMoving` 1076, `isVeryNearAssignedPlace` 1109, `isWalking` 1116, `collideWithEntity`/`applyEntityCollision` 1135, `processInteract` 1542, HomeDimensionId load 1599, `reset` 1667, `updateTasks` 2126), `entity/data/DataAI.java` (load 244: orientation on load 277), `ai/movement/EntityAIReturn.java`, `ai/target/EntityAILook.java`, `ai/target/EntityAIWatchClosest.java`, `constants/AiMutex.java`. Where this plan and that code disagree, the code wins unless a ruling says otherwise; ledger each deviation as a `Ruling:` line with its cost if wrong. `origin/1.20.1` may only be read for Mojang-name mapping.
- User rulings from stage 2b stay in force. HomeDimension (spec goal 1, user ruling 2026-11-09): int `HomeDimensionId` written only for overworld 0 / nether -1 / end 1, string `HomeDimension` always written and wins on load; neither key (or an unknown int) → the dimension the NPC is first added in.
- `NpcNavRange` is the constant 32 (`EntityCustomNpc.NAV_RANGE`); `DodgeGoal.NAV_RANGE` refers to it. Targeting keeps `FOLLOW_RANGE = AggroRange`.
- No renamed or nested NBT keys. Client-only classes only under `noppes.npcs.client`. No mixins, no access transformers.
- 1.12.2 mutex → 1.21 flags: PASSIVE → `MOVE`, LOOK → `LOOK`. Goal priorities (1.12.2 order kept): `FloatGoal` 0, `NpcReturnGoal` 1, `NpcWatchClosestGoal` 3 (StandingState 0, 2, 4 only, as 1.12.2), `NpcLookGoal` 4, sprint 7, panic/pounce 8, tactic 9. The vanilla `LookAtPlayerGoal`/`RandomLookAroundGoal` go. Movement and look goals are added for AIDisabled NPCs too (1.12.2 `addRegularEntries` runs before the AIDisabled check); a killed NPC still gets none. The three new goals override `requiresUpdateEveryTick()` → true (their counters are per tick).
- Every 1.21.11 API is checked in the sources extracted at `/tmp/claude-1000/-home-andre-Documents-CustomNPCs-NeoForge/0b208129-2fde-4e5b-bd26-0bd49eacefc5/scratchpad/src` (unzip more packages from `build/moddev/artifacts/neoforge-21.11.48-sources.jar` there as needed), never from memory. Known: `Entity.push(Entity)` only moves a side whose `isPushable()` is true; explosions use `push(Vec3)` and knockback sets the motion directly, so gating `isPushable()` (not `push(double,double,double)`) refuses only entity shoves; `PathNavigation.setRequiredPathLength(float)`; `Entity.teleport(TeleportTransition)` returns the new entity on a dimension change; `DefaultRandomPos.getPosTowards(mob, radius, yRange, vec, Math.PI / 2)` is the 1.12.2 `findRandomTargetBlockTowards`.
- Ledger: `.superpowers/sdd/2026-11-10-stage-2c1-standing-home-interaction/progress.md` (format of the 2b-4 ledger), `check.sh` copied from the 2b-4 ledger with `L=` changed. `set -o pipefail` in every piped command; long output to a file in the ledger dir, read only its tail. Each task: RED seen for the right reason, `check.sh` green, ledger line, local commit on `neoforge-1.21.11`. **Do not push.**
- GameTests go in a new `gametest/NpcMovementGameTests.java` (arena, `FUNCTIONS` registered in `NpcGameTests.register`/`registerInstances` like `NpcRangedGameTests`). Spawn through `NpcCombatGameTests.npc()/aggressive()`, set all data at spawn, wait 2 ticks before measuring positions, never register `onEachTick` inside a scheduled callback, assert the precondition of every guard.

### Proposed rulings (need the human partner's answer before Task 1)

1. **Combat leash anchor** (1.12.2 bug fix): 1.12.2 measured "too far" from `endPos`, the end of the *last return walk*, which is null until the NPC has walked home once, so a freshly placed NPC was never leashed. After the leash fired, the combat flag (cleared only 40 ticks later) stopped the goal at once, and the NPC ended up pathing straight home. **Proposed:** measure from where the fight started (`preAttackPos`, as the spec says); after the pull-back the NPC keeps walking to the fight start while it has no target, then goes home. Cost if wrong: a leashed NPC walks via the fight start instead of straight home.
2. **600-tick give-up really teleports** (1.12.2 bug fix): at tick 601 1.12.2 only re-pathed and the goal restarted with a fresh count, so an NPC with a partial path could retry forever. **Proposed:** after 600 ticks the NPC teleports to the point it is walking to (the spec's "give-up must hold"). The 1.12.2 teleport when no path or a one-node path can be built stays. Cost if wrong: NPCs teleport home where 1.12.2 ones kept walking into walls.
3. **AIDisabled NPCs still stand, look, return and stop for clicks** (plain design, spec vs 1.12.2): the spec says no interaction "with `AIDisabled`", but 1.12.2 `addInteract` checks vanilla NoAI (`isAIDisabled()`), not the `AIDisabled` key, and adds the return and look goals to AIDisabled NPCs too. **Proposed: 1.12.2.** `AIDisabled` keeps meaning "no combat, no job/role"; vanilla `NoAI` NPCs do nothing (they have no goals running). Cost if wrong: "statue" NPCs set with `AIDisabled` turn their heads and walk home; such users would set `NoAI` instead.
4. **The body stays at `Orientation` for `StandingState` 3 and 4 on the client too** (player-experience): 1.12.2 never sent the body yaw, so the client's body helper slowly turned the body after the head (type 3 "head" and type 4 "eye rotation" NPCs drifted). **Proposed:** a synced fixed body yaw while the look goal holds a type 1/3/4 NPC; on load the orientation is applied to body, yaw and head for types 1, 3, 4 (1.12.2: head only). Cost if wrong: a few bytes of sync per NPC; the body no longer follows the head for these types.
5. **`addInteract` clears old partners only when stale** (1.12.2 bug fix): 1.12.2 cleared the partner list when the last interaction was *less* than 9 seconds ago (the test is inverted), so a second click dropped the other partners. **Proposed:** clear when the last interaction is 180 ticks or older. Cost if wrong: none visible.
6. **Unknown home dimension never teleports** (player-experience): a `HomeDimension` naming a dimension that is not loaded (removed datapack/mod) is kept in the save, and the NPC is treated as at home in its current dimension. Cost if wrong: such an NPC stays where it is instead of vanishing into nothing.
7. **The home height is cached for 20 ticks** (plain design, anti-goal "100 idle NPCs"): 1.12.2 rescanned the blocks on every `getStartYPos()` call (several per tick per NPC). **Proposed:** recompute when the start position, offsets or movement type change, or after 20 ticks. Cost if wrong: a block placed on the home spot raises the home point up to 1 s late.

Kept as 1.12.2 without asking (plain design): the return walks at speed ×2.0 with intermediate points beyond 32 blocks and 5 alternating retries; the last 1.5 blocks are a direct approach that snaps when within 0.05; a goal that stops leaves the navigation path running (1.12.2 `resetTask` never cleared it), which also makes the Retreat "stop inside aggro range" rule cosmetic; the leash needs the NPC to have no path (it fires when the NPC stops, e.g. in melee range or shooting); right-clicking claims the click on the client unless the NPC is attacking (held items are not used on it) while the server lets item interactions such as name tags through; interaction is refused while attacking, without `stopAndInteract`, for a dead partner, and for a player the NPC's faction is aggressive to; the shelter checks in the return goal arrive with shelter in 2c-3; wander/path branches of the return goal arrive in 2c-2.

## Review Focus

1. **NPC placed on a non-full block** (slab, carpet, path, farmland) or a ledge: the home height is the collision top, so it settles and never loops on the return. → Task 1 `home_y_is_top_of_slab`, Task 4 `npc_on_slab_settles`.
2. **Displaced into a spot it cannot walk out of:** it is teleported home within the give-up, not stuck for good. → Task 4 `walled_in_npc_is_teleported_home`.
3. **Home dimension missing** (removed datapack): no teleport, no crash, key kept. → Task 1 `unknown_home_dimension_never_teleports`.
4. **Player clicking repeatedly or walking off:** interaction ends (2 s after the last click without a near partner, 9 s at most), then the NPC resumes. → Task 5 `interaction_lasts_while_partner_stays_close`, `far_partner_is_dropped`.
5. **`StandingState` changed at runtime** (`/data merge`): the goals rebuild and a released NPC's body follows its head again. → Task 3 `switching_standing_state_releases_body`.

---

### Task 1: Home point, home dimension and navigation reach

**Files:**
- Create: `src/main/java/noppes/npcs/entity/NpcHome.java`, `src/main/java/noppes/npcs/gametest/NpcMovementGameTests.java`, `src/test/java/noppes/npcs/entity/NpcHomeTest.java`
- Modify: `entity/EntityCustomNpc.java` (home methods, `reset()`, save/load, `onAddedToLevel`, `rebuildGoals` sets the reach), `ai/attack/DodgeGoal.java`, `ai/attack/CommanderGoal.java`, `ai/selector/NpcAttackSelector.java` (use the home point), `gametest/NpcGameTests.java` (register the new class)

**Interfaces:**
- Produces:
  - `NpcHome.offset(int block, float bodyOffset): double` = `block + bodyOffset / 10`; `NpcHome.legacyDimensionId(String dimension): OptionalInt` (`minecraft:overworld` 0, `minecraft:the_nether` -1, `minecraft:the_end` 1); `NpcHome.dimensionForLegacyId(int id): Optional<String>`.
  - `EntityCustomNpc.NAV_RANGE = 32`; `getStartXPos(): double`, `getStartYPos(): double`, `getStartZPos(): double`, `getHomePosition(): Vec3`; `isVeryNearAssignedPlace(): boolean` (|dx|, |dz| ≤ 0.1, |dy| ≤ 0.6); `getHomeDimension(): String` (null before first add), `setHomeDimension(String)`; `isInHomeDimension(): boolean` (true when the home level is not loaded, ruling 6); `teleportHome(): Entity` (same dimension: `teleportTo` the home point; otherwise `teleport(new TeleportTransition(homeLevel, home, Vec3.ZERO, yRot, xRot, DO_NOTHING))`; returns the NPC that ends up home).
  - `getStartYPos` ports `calculateStartYPos` against the **home** level: from the start block down to the level's min Y, the highest `VoxelShape.max(Y)` of `level.getBlockCollisions(null, layer)` where `layer` is the 1-block layer `±(max(bbWidth, 0.2)/2 − 0.01)` around the start X/Z; a swimming NPC (`MovementType` 2) skips water at or above the start Y; nothing found → the start block Y. Cached per ruling 7.
  - Save: `HomeDimension` (string) and `HomeDimensionId` (only when `legacyDimensionId` has a value). Load: string wins; else the int if known; else unset until `onAddedToLevel` sets the current dimension.
  - `reset()` teleports with `teleportHome()` as its **last** step (the copy made by a dimension change carries the reset state) when `ReturnToStart`, no owner, not a passenger; it no longer uses `start + 0.5`.
  - `rebuildGoals()` calls `getNavigation().setRequiredPathLength(NAV_RANGE)`.

- [ ] **Step 1: Write failing tests.** JUnit `NpcHomeTest`: `offsetFiveIsBlockCentre` (`offset(3, 5f) == 3.5`, `offset(-2, 0f) == -2.0`, `offset(0, 9.99f) == 0.999`); `legacyIdsMapBothWays` (the three pairs; `legacyDimensionId("mymod:moon")` empty; `dimensionForLegacyId(7)` empty). GameTests (`NpcMovementGameTests`): `home_point_is_start_block_centre` (default NPC at CENTER: home = CENTER + (0.5, 0, 0.5) absolute, Y = floor top; `isVeryNearAssignedPlace()` after 2 ticks); `home_point_follows_offsets` (`PositionOffsetX` 0, `PositionOffsetZ` 9 → home X = block + 0, Z = block + 0.9); `home_y_is_top_of_slab` (bottom slab on the start block → home Y = block Y + 0.5); `home_y_scans_down_to_ground` (start pos 3 blocks above the floor → home Y = floor top); `home_dimension_round_trip` (fresh NPC saves `HomeDimension` "minecraft:overworld" and `HomeDimensionId` 0; a tag with only `HomeDimensionId` -1 loads "minecraft:the_nether"; a tag with both, string "minecraft:the_end" and int -1, loads the end; "mymod:moon" loads and saves back with no `HomeDimensionId`; no keys → current dimension after adding); `unknown_home_dimension_never_teleports` ("mymod:moon", displaced 3 east, `reset()` → same NPC, same level, at the home point); `reset_takes_npc_home_across_dimensions` (precondition: the server has `Level.NETHER`; an NPC loaded with `HomeDimension` overworld and `StartPosNew` = CENTER absolute, added to the nether at y 130; `reset()` → an NPC with that UUID is in the test level within 0.01 of the home point and the nether one is removed); `reset_uses_home_point_offsets` (offset X 2, displaced, `reset()` → X = block + 0.2); `navigation_reaches_nav_range` (AggroRange 8; `createPath` from x 2 to x 30 along the arena → `canReach()`).
- [ ] **Step 2: Run** `check.sh` → compile failure (RED); after stubbing the signatures, the GameTests fail on the asserts (ledger which).
- [ ] **Step 3: Implement** the Interfaces above; Dodge/Commander/selector use `getStartXPos/YPos/ZPos`.
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Port the NPC home point and home dimension`.

---

### Task 2: Pushes and jumps

**Files:**
- Modify: `entity/EntityCustomNpc.java`
- Test: `NpcMovementGameTests`

**Interfaces:**
- Consumes: none.
- Produces: `isWalking(): boolean` = `MovingState != 0 || isAttacking() || isFollower() || !getNavigation().isDone()` (server; on the client only the first three terms are known: `false` unless attacking); `isPushable()` = `super.isPushable() && CanBeCollide && isWalking() && !isKilled()`; `pushEntities()` does nothing when `CanBeCollide` is false; `setJumping(boolean)` refuses `true` unless `isWalking()`, in water or in lava.

- [ ] **Step 1: Write failing tests:** `idle_npc_is_not_shoved` (two NPCs 0.3 apart, ReturnToStart false: an idle default one and a `MovingState` 1 one; after 20 ticks the idle one is within 0.02 of its start and the walker moved > 0.1 — the precondition that they collided); `walking_npcs_shove_each_other` (both `MovingState` 1: both moved > 0.1); `can_be_collide_false_neither_pushes_nor_is_pushed` (both walkers, one with `CanBeCollide` false: neither moved > 0.02); `idle_npc_refuses_jumps` (`onEachTick` from test start calls `getJumpControl().jump()`; over 20 ticks Y stays at the floor); `walking_npc_jumps` (same with `MovingState` 1: Y rises above floor + 0.3 at some tick); `idle_npc_is_still_knocked_back` (guard: `knockback(1, 1, 0)` on an idle NPC, ReturnToStart false → moved > 0.3 after 5 ticks).
- [ ] **Step 2: Run** `check.sh` → the shove/jump tests FAIL, the knockback guard passes.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Refuse entity shoves and jumps while an NPC stands`.

---

### Task 3: Standing and looking

**Files:**
- Create: `ai/NpcLook.java`, `ai/target/NpcLookGoal.java`, `ai/target/NpcWatchClosestGoal.java`, `ai/control/NpcBodyRotationControl.java` (common package `noppes.npcs.ai.control`), `src/test/java/noppes/npcs/ai/NpcLookTest.java`
- Modify: `entity/EntityCustomNpc.java` (`DATA_FIXED_YAW`, `createBodyControl`, `rebuildGoals`, `lookGoal` field, `isMoving()`, orientation on load)

**Interfaces:**
- Produces:
  - `NpcLook.yawOf(double lookX, double lookZ): float` (= `atan2(lookZ, lookX)` in degrees − 90, Minecraft yaw); `NpcLook.randomAngle(int standingType, int orientation, double r): double` (radians: type 3 → `toRadians(orientation) + PI/5 + 3PI/5 · r`, else `2PI · r`).
  - `NpcLookGoal(EntityCustomNpc)`, flag `LOOK`, 1.12.2 `EntityAILook` minus animations/`forced` rotate (scripts): canUse = not attacking, navigation done, alive, not killed; StandingState 0 starts at 0.4 %/tick while not interacting and idle; looks at the closest interacting partner within 12 (farther ones removed from the list), else for types 2/4 at the closest player within 16, else the random look; head speed 10, pitch `getMaxHeadXRot()`; types 1/4 set `yRot`, `yBodyRot` (and `yHeadRot` when not looking at someone) to `Orientation`; sets `DATA_FIXED_YAW` to `Orientation` for types 1/3/4 while running, NaN on `stop()`.
  - `NpcWatchClosestGoal(EntityCustomNpc, float maxDistance, float chance)` (rebuildGoals passes 5, 0.002f), flag `LOOK`, 1.12.2 `EntityAIWatchClosest` with `LivingEntity`: the attack target if any, else (not `isMoving()`, type 0 or 2) the nearest living entity in the box grown (5, 3, 5); needs `canSee`; looks 60..119 ticks; continues while not interacting/attacking, both alive, `isInRange(5)`.
  - `EntityCustomNpc.isMoving(): boolean` (1.12.2 formula, speed `0.069 · 0.25 / MOVEMENT_SPEED`); `public NpcLookGoal lookGoal`; `getFixedBodyYaw(): float` (NaN = free); the interaction seam Task 5 fills: `public final List<LivingEntity> interactingEntities` (empty) and `isInteracting()` returning false.
  - `NpcBodyRotationControl extends BodyRotationControl`: `clientTick()` sets `yBodyRot` to the fixed yaw when it is not NaN, else `super.clientTick()`.
  - Load: for StandingState 1, 3, 4, `readAdditionalSaveData` sets `yRot`, `yBodyRot`, `yHeadRot` to `Orientation` (ruling 4).

- [ ] **Step 1: Write failing tests.** JUnit `NpcLookTest`: `headArcStaysWithin54Degrees` (for r in 0, 0.25, 0.5, 0.75, 1 with orientation 90: `yawOf(cos a, sin a)` of `randomAngle(3, 90, r)` lies in [36, 144]); `yawOfMatchesMinecraft` (`yawOf(0, 1) == 0` (south), `yawOf(-1, 0) == 90` (west), `yawOf(1, 0) == -90`). GameTests: `standing_manual_holds_orientation` (StandingState 1, Orientation 90, survival player 3 north: after 20 ticks head, yaw and body within 1° of 90 and `getFixedBodyYaw() == 90`); `standing_stalking_faces_closest_player` (state 2, player 5 east: head yaw within 10° of -90 after 20 ticks); `standing_head_turns_within_arc` (state 3, orientation 0: every tick for 200 ticks `wrapDegrees(yHeadRot)` within [-55, 55]; body within 1° of 0); `standing_eye_tracks_player_body_held` (state 4, orientation 180, player 5 east: head within 10° of -90, body within 1° of 180); `standing_body_random_look_turns_head` (state 0, `getRandom().setSeed(1)`, `lookGoal.start()`: 10 ticks later head yaw differs from the start by > 5°); `watch_closest_picks_nearby_entity` (state 0, a pig 3 away: `new NpcWatchClosestGoal(npc, 5, 1f).canUse()` true; pig at 7 → false; state 1 NPC → false); `orientation_applied_on_load` (tag StandingState 1, Orientation 45 → head and body 45 right after load); `default_npc_has_no_vanilla_look_goals` (no `LookAtPlayerGoal`/`RandomLookAroundGoal` among the goals; an `NpcLookGoal` is); `switching_standing_state_releases_body` (state 1 NPC; after 5 ticks set state 0; 3 ticks later `getFixedBodyYaw()` is NaN).
- [ ] **Step 2: Run** `check.sh` → compile failure, then the asserts fail (ledger which).
- [ ] **Step 3: Implement**; `rebuildGoals` adds the goals at the priorities in Global Constraints and moves the response goals to 7/8/9.
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Port the 1.12.2 standing and look goals`.

---

### Task 4: Return to start (standing branch, combat leash, give-up, dimensions)

**Files:**
- Create: `ai/movement/NpcReturnGoal.java`
- Modify: `entity/EntityCustomNpc.java` (`returnGoal` field, `rebuildGoals`)
- Test: `NpcMovementGameTests`

**Interfaces:**
- Consumes: Task 1 home methods, `teleportHome()`, `isInHomeDimension()`, `NAV_RANGE`; Task 3's `isInteracting()` seam (Task 5 fills it).
- Produces: `NpcReturnGoal(EntityCustomNpc)`, flag `MOVE`, priority 1, `MAX_TOTAL_TICKS = 600`; 1.12.2 `EntityAIReturn` with rulings 1 and 2:
  - canUse: `ReturnToStart`, no owner, not follower, not a passenger, not killed, navigation done, not interacting; panic (`OnAttack` 1) refuses while burning or with a target; while attacking: records the fight start once (`wasAttacked`, `preAttackPos`) and starts only when too far (> `2 × AggroRange`, + `WalkingRange` for `MovingState` 1, measured from `preAttackPos`; or wrong dimension); after a fight (`wasAttacked`) starts; wrong dimension starts; `MovingState` 0 starts when not very near the home point (1 and 2: false until 2c-2).
  - canContinueToUse: alive, not follower/killed/passenger/interacting, not very near home, `(!isAttacking() || (leashed && getTarget() == null))`, `(!navigationDone || !wasAttacked || tooFar)`, `totalTicks ≤ 600`, Retreat (`OnAttack` 2) only while farther than `AggroRange` from home.
  - tick: the 1.12.2 `updateTask` (finish approach within 1.5 blocks when not after a fight; stuck retries every 10 ticks, alternating straight and `DefaultRandomPos.getPosTowards` points, up to 5); at `totalTicks > 600` teleports to the current end point (ruling 2). `tryBackHome`: after a fight `dropTarget()` (past the priority lock) and sets `leashed`; wrong dimension → `teleportHome()`; else `createPath(x, y, z, 0)` + `moveTo(path, 2.0)`, teleport when the path is null or one node.
  - stop(): `wasAttacked = false`, `leashed = false`; the navigation is not stopped (1.12.2).

- [ ] **Step 1: Write failing tests:** `displaced_npc_walks_home` (default NPC teleported 4 east after 2 ticks; within 200 ticks `isVeryNearAssignedPlace()`; ends within 0.1); `return_to_start_off_stays_displaced` (guard: 60 ticks later still > 3 away); `walled_in_npc_is_teleported_home` (glass ring 2 high around a spot 6 east, NPC teleported into it: precondition it is still inside the ring 10 ticks later, then very near home before the timeout); `npc_on_slab_settles` (bottom slab under CENTER: after 40 ticks the return goal is not running and the position changed < 0.02 over the next 40); `combat_leash_pulls_npc_back_to_fight_start` (aggressive NPC, AggroRange 4, teleported to A = home + (0, 6) north with `setTarget(NoAI pig)` beside it; 5 ticks later NPC and pig teleported to A + 10 east; then: target dropped while the pig is alive and within 2 blocks (the leash, not the range), the NPC comes within 1.5 of A, and finally very near home); `fight_start_is_reached_after_target_dies` (NPC teleported to A = home + (0, 6) with `setTarget` on a NoAI pig 4 east of A; once the NPC is within 2 of the pig, kill the pig; the NPC then comes within 1.5 of A before it is very near home — the straight line from the pig to home passes 3.3 blocks from A); `panic_npc_does_not_return_while_targeted` (OnAttack 1, displaced, target kept for 40 ticks: the return goal never runs); `riding_npc_does_not_return` (displaced NPC riding a minecart: 60 ticks later still a passenger, return goal never ran); `npc_in_wrong_dimension_returns_home` (precondition `Level.NETHER` exists; NPC loaded with `HomeDimension` overworld and `StartPosNew` = CENTER absolute, added to the nether at y 130 with its chunk forced; within 40 ticks an NPC with that UUID is in the test level very near home; unforce the chunk at the end).
- [ ] **Step 2: Run** `check.sh` → FAIL (no return goal); the guard passes.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `check.sh` → green; existing combat/death tests that move NPCs may now see them walk home — fix by setting `ReturnToStart` false at spawn where the test is not about returning, and ledger each changed test.
- [ ] **Step 5: Commit** `Port the 1.12.2 return-to-start goal`.

---

### Task 5: Interaction (stop and look at the clicking player)

**Files:**
- Modify: `entity/EntityCustomNpc.java`
- Test: `NpcMovementGameTests`

**Interfaces:**
- Consumes: Task 3 `NpcLookGoal` (looks at `interactingEntities`), Task 4 `NpcReturnGoal` (checks `isInteracting()`).
- Produces: fills Task 3's `interactingEntities` / `isInteracting()`; `addInteract(LivingEntity)` (refused without `stopAndInteract`, while attacking, for a dead entity, for a vanilla `NoAI` NPC; clears the list when the last interaction is ≥ 180 ticks old (ruling 5); stops the navigation; records `lastInteract = tickCount`; adds the entity once); `isInteracting(): boolean` (`tickCount − lastInteract < 40` or, with `stopAndInteract`, a non-empty list and `< 180`); every 20 ticks in `aiStep` the list drops dead/removed entities and disconnected `ServerPlayer`s; `reset()` clears it. `interact()` for a live NPC, main hand: client → `SUCCESS` unless attacking; server → `addInteract(player)` when the faction is not aggressive to the player and not attacking, then `super.interact`.

- [ ] **Step 1: Write failing tests:** `right_click_makes_npc_interact_and_look` (player 3 north calls `npc.interact(player, MAIN_HAND)`: `isInteracting()`; after 10 ticks head within 10° of the player's direction); `right_click_stops_return_walk` (NPC displaced 5 east and walking home (precondition: navigation not done); click: navigation done next tick, still > 3 from home 30 ticks later; after the player is discarded the NPC is very near home before the timeout); `interaction_lasts_while_partner_stays_close` (player stays 3 away: interacting at tick 150, not at tick 200); `far_partner_is_dropped` (player teleported 13 away after 5 ticks: not interacting 50 ticks after the click); `attacking_npc_ignores_right_click` (target set, attacking: click → not interacting); `stop_and_interact_off_ignores_right_click`; `aggressive_faction_ignores_right_click` (faction 2 NPC, creative player: not interacting); `killed_body_click_is_not_interaction` (guard: killed NPC, click → not interacting, 2b-3 loot path unchanged).
- [ ] **Step 2: Run** `check.sh` → FAIL; the guard passes.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Stop and look at a right-clicking player`.

---

### Task 6: Exit tests, docs

**Files:**
- Modify: `NpcMovementGameTests`, `docs/PORTING_PLAN.md`
- Test: `NpcMovementGameTests`

- [ ] **Step 1: Write the exit tests** (acceptance, no RED expected): `exit_default_npc_behaves_like_1122` (fresh default NPC and a survival player 3 away: stands within 0.1 of the block centre; teleported 4 east → walks back; a `MovingState` 1 NPC placed 0.3 away does not move it; the player is never hit and the NPC never targets over the run; a right-click makes it interact and face the player); `exit_fighting_npc_is_leashed_and_returns` (aggressive NPC, AggroRange 4, dragged past 8 blocks: target dropped, back at the fight start, then home); `exit_npc_in_other_dimension_goes_home_on_reset`.
- [ ] **Step 2: Run** `check.sh` → green; then the GameTests 3 times (`./gradlew runGameTestServer` ×3, logs `final-gt{1,2,3}.log`) → stable. Ledger the counts (JUnit 98 → ?, GameTests 162 → ?).
- [ ] **Step 3: Update `docs/PORTING_PLAN.md`:** a "2c-1 ✅" paragraph (what is ported, the accepted rulings, what is left for 2c-2..4) and the 2c-1 runClient list appended to "Manual runClient checks still owed": StandingState 1 body and head hold `Orientation` with no drift; 3 turns only the head inside the arc; 4 head follows you while the body stays; 0 looks around now and then and watches you; a right-clicked NPC stops and turns its head to you and food in hand is not eaten; walking into a default NPC does not push it and you bounce off; a displaced NPC walks back and stands still on its spot (no jitter); orientation survives a reload; an NPC sent to the Nether with `/execute in` comes back home.
- [ ] **Step 4: Commit** `Finish stage 2c-1: exit tests and porting plan`.

Then: one fresh Opus reviewer on the slice diff, one fix pass for Critical/Important (re-graded by player effect first), Minors to the ledger as deferred, GameTests 3× again after the fixes.
