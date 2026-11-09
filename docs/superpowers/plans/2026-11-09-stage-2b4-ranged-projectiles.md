# Stage 2b-4: Ranged Attacks and Projectiles Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An NPC with an item in its projectile slot shoots it at its target per `DataRanged` (range, delays, burst, shot count, accuracy, indirect fire) and switches to melee inside `DistanceToMelee`. The shot is an `EntityProjectile` that flies, hits, sticks and applies the `DataRanged` projectile settings (speed, damage, knockback, size, area, trail, gravity, acceleration, glow, spin, stick, effect, sounds) as 1.12.2 does.

**Architecture:** `noppes.npcs.entity.projectile.EntityProjectile extends Projectile` (vanilla owner handling, own `tick()` ported from 1.12.2 `onUpdate`) with its pure maths in `ProjectileMath` (JUnit). The ranged half of 1.12.2 `EntityAICustom` goes into `AbstractTacticGoal` (the `isRanged()` seam becomes real); the burst/delay state machine is a small `RangedBurst` class (JUnit) driven from `EntityCustomNpc.aiStep` every tick, like 1.12.2 `aiAttackTarget.update()`. `EntityCustomNpc.performRangedAttack` ports `attackEntityWithRangedAttack` + `shoot`. The client renderer draws the flying item (arrow model for arrows, 3D item or camera-facing sprite otherwise).

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11 (Parchment), ModDevGradle 2.0.148, Java 21, JUnit 5, registry-based GameTests.

**Spec:** `docs/superpowers/specs/2026-11-08-stage-2b-combat-design.md` (slice 2b-4: ranged half of goal 4, goal 5; goal 8 tests for them). Owed list: `docs/PORTING_PLAN.md` "Still owed by 2b".

## Global Constraints

- Source of truth: `/home/andre/Documents/CustomNPCs-Unofficial` master (read-only); paths below are under `src/main/java/noppes/npcs/` there. Main sources: `ai/attack/EntityAICustom.java` (`tryToCauseDamage`, `update`, `updateTask`), `ai/attack/EntityAINoTactic.java`, `entity/EntityProjectile.java` (whole file), `entity/EntityNPCInterface.java` (`attackEntityWithRangedAttack` 595, `shoot` 2004/2018, `onLivingUpdate` 1313 calls `aiAttackTarget.update()`, `isOnSameTeam` 1085), `entity/data/DataRanged.java` (`getDelayRNG`, `getSound*`), `api/constants/ParticleType.java`, `CustomNpcs.java:154` (`ProjectileLifespan = 1200`), `client/renderer/RenderProjectile.java`. Where this plan and that code disagree, the code wins unless a ruling says otherwise; ledger the deviation as a `Ruling:` line with its cost if wrong. The `origin/1.20.1` branch may only be read for Mojang-name mapping.
- User rulings from 2b-2/2b-3 stay in force (0-damage hits never provoke, AIDisabled NPCs never target, AttackInvisible, DirectLOS, NPC melee not difficulty-scaled, …).
- Only code from that repo (CC BY-NC 3.0) and the NeoForge MDK may be copied. No decompiled jars, no CannibalVox code. Check every 1.21.11 API in the sources jar extracted at `/tmp/claude-1000/-home-andre-Documents-CustomNPCs-NeoForge/1b9eeaf8-961d-43ac-81e0-449fc3ffcf58/scratchpad/src`, never from memory.
- No renamed `DataRanged` keys. Projectile NBT uses the 1.12.2 `EntityProjectile` keys (`isArrow`, `canBePickedUp`, `damagev2`, `punch`, `size`, `velocity`, `explosiveRadius`, `effectDuration`, `gravity`, `accelerate`, `glows`, `PotionEffect`, `trailenum`, `Render3D`, `Spins`, `Sticks`, `accuracy`, `inGround`, `shake`, `xTile`/`yTile`/`zTile`, `direction`, `Item`) except: `Item` in the 1.21.11 `ItemStack` format (2b-1 decision), the owner in vanilla's `Owner` (from `Projectile`), and `inTile`/`inData` (numeric block ids, gone in 1.21) replaced by `inBlockState`. Ledger these.
- A freshly placed default NPC must still stand still and be harmless (its projectile slot is empty, so it never shoots).
- Client-only classes only under `noppes.npcs.client`. No mixins, no access transformers.
- Every task: `set -o pipefail` in every piped command, long output redirected to a file in the ledger dir and only its tail read. Each task ends with `.superpowers/sdd/2026-11-09-stage-2b4-ranged-projectiles/check.sh` green, a ledger line, and a local commit on `neoforge-1.21.11`. **Do not push.**
- GameTests: spawn NPCs through `NpcCombatGameTests.npc()/aggressive()` (ChanceBlockDamage 0), set all data at spawn (a later setter rebuilds goals next tick), wait 2 ticks before measuring positions, never register `onEachTick` inside a scheduled callback, and check that a test passing in RED passes for the right reason.

### Rulings (accepted by the human partner, 2026-11-09)

1. **Entity id** (plain design, spec vs 1.12.2): the spec names `customnpcs:projectile`; 1.12.2 registered `customnpcs:customnpcprojectile`. **Proposed: `customnpcs:customnpcprojectile`**, the 1.12.2 id, as 2a kept `customnpc`, so `/summon` commands and scripts that name it keep working. Cost if wrong: a rename before release.
2. **NPC projectile damage is not difficulty-scaled** (player-experience choice): 1.12.2 used vanilla `thrown` damage, which *is* difficulty-scaled for non-player throwers, so in peaceful NPC arrows did 0 to players while NPC melee (2b-3 ruling) hurts them. **Proposed:** a damage type `customnpcs:npc_projectile` with message id `thrown` (same death messages and `arrow` resistance alias as 1.12.2), `"scaling": "never"`, in `#minecraft:is_projectile` and the other tags vanilla `thrown` is in. Players fired at by a non-NPC owner (none in 2b) would keep vanilla `thrown`. Alternative: vanilla `thrown`, scaled, 0 in peaceful. Cost if wrong: switch the type's scaling.
3. **Projectile knockback `pImpact` is applied** (1.12.2 bug fix): 1.12.2 saved it, showed it in the GUI as "Knockback", copied it into the projectile (`punch`) and never used it. **Proposed:** vanilla Punch formula (`AbstractArrow.doKnockback`): on a damaging hit, push the target along the projectile's horizontal flight direction by `pImpact * 0.6`, scaled by `1 - KNOCKBACK_RESISTANCE`, plus 0.1 up. Cost if wrong: archers knock targets back.
4. **The ballistic reach cap only applies to projectiles with gravity** (1.12.2 bug fix): 1.12.2 capped the firing range at `maxBallisticRange(speed)` even with `pPhysics` off, where the shot flies straight forever (a slow straight shot, e.g. `pSpeed` 5, had its range cut from 15 to 7.4). Cost if wrong: slow non-gravity shooters fire from further away.
5. **A projectile finds its thrower again after a reload, whatever it is** (1.12.2 bug fix): 1.12.2 looked the UUID up among players only, so an NPC's arrow loaded from disk hit with no attacker (no retaliation, no faction defence, no kill credit). Vanilla `Projectile`'s `EntityReference` owner resolves any entity. Cost if wrong: none known.
6. **`AimWhileShooting` stays data only until the animations stage** (scope): in 1.12.2 it only raises the arms into the aiming pose, which belongs with the stage 4 model/animation work. Cost if wrong: archers shoot with arms down until stage 4.

Kept as 1.12.2 without asking (plain design): the projectile item is never used up; NPC shots can never be picked up; shots pass through the shooter's friends (same faction NPCs, the owner, players its faction is friendly to) and through creative/spectator players; the shooter is immune to its own shot for its first 25 ticks; a 0-damage shot hits for 0.001; 1200-tick lifespan in the air and in the ground (`ProjectileLifespan`, a constant until the config stage); the burst state machine with its wind-up wait and its timing quantised to the tactic's 6-tick step; explosions break blocks only with `mobGriefing` (vanilla `ExplosionInteraction.MOB`); scripted events (`RangedLaunchedEvent`, `ProjectileEvent`) and the soulstone callback wait for stages 5 and items.

## Review Focus

1. **No friendly fire:** a shot that crosses a same-faction NPC or a friendly player flies on and still reaches the target. → Task 2 `shot_passes_through_friends`.
2. **Out of sight:** with `FireIndirect` 0 or 1 the NPC does not shoot through a wall; with 2 it lobs over. → Task 4 `no_shot_without_sight`, `fire_indirect_2_shoots_without_sight`.
3. **Projectile across save/unload:** a flying shot keeps its settings and owner; a stuck one stays stuck and despawns after the lifespan. → Task 1 `projectile_round_trips`, `stuck_projectile_despawns_after_lifespan`.
4. **Melee/ranged switch both ways:** walking in and out of `DistanceToMelee` swaps modes without a stuck delay (melee hits resume, shots resume). → Task 6 `exit_ranged_npc_shoots_then_switches_to_melee`.
5. **Killed or AIDisabled shooter:** never shoots; a shot already flying still lands. → Task 4 `ai_disabled_never_shoots`, `killed_npc_never_shoots`.

---

### Task 1: `EntityProjectile` entity: registration, synced data, flight, save/load

**Files:**
- Create: `src/main/java/noppes/npcs/entity/projectile/EntityProjectile.java`, `src/main/java/noppes/npcs/entity/projectile/ProjectileMath.java`, `src/main/java/noppes/npcs/gametest/NpcRangedGameTests.java`
- Modify: `registry/NpcEntities.java`, `gametest/NpcGameTests.java` (register `NpcRangedGameTests.FUNCTIONS` on the arena), `assets/customnpcs/lang/en_us.json` (`entity.customnpcs.<id>`)
- Test: `src/test/java/noppes/npcs/entity/projectile/ProjectileMathTest.java`, `NpcRangedGameTests`

**Interfaces:**
- Produces:
  - `NpcEntities.PROJECTILE: DeferredHolder<EntityType<?>, EntityType<EntityProjectile>>` (id per ruling 1), `MobCategory.MISC`, `sized(0.25f, 0.25f)`, `clientTrackingRange(4)` (1.12.2 tracker 64 blocks), `updateInterval(3)`.
  - `ProjectileMath.GRAVITY = 0.03`; `maxBallisticRange(double speed, double eyeHeight): double` (1.12.2 formula, 0 for speed <= 0); `angleForXYZ(float speed, double dy, double horizontal, boolean arc): float` (1.12.2 `getAngleForXYZ`, 45 when no solution); `inaccuracy(int accuracy): float` = `20 - floor(accuracy / 5)`.
  - `EntityProjectile(EntityType, Level)` and `EntityProjectile(Level, LivingEntity thrower, ItemStack item)`: 1.12.2 constructor placement (thrower eye height − 0.1, offset by `cos/sin(yRot) * 0.1`), owner set, `isArrow` = `item.is(ItemTags.ARROWS)`.
  - `applyRanged(DataRanged r)`: 1.12.2 `getStatProperties` (damage, punch, accelerate, explosiveRadius, effect, duration, amplify, trail, size, glows, speed, gravity, 3D, spin, stick).
  - `shoot(double dx, double dy, double dz, float angle, float inaccuracy)`: 1.12.2 `shoot` (pitch = angle with gravity, else the direct pitch; gaussian spread `0.0075 * inaccuracy`; times speed; acceleration = unit direction × 0.1). Overrides nothing in `Projectile` (different signature).
  - Synced: `DATA_ITEM` (ItemStack), `DATA_VELOCITY` (int, `pSpeed`), `DATA_SIZE` (int), `DATA_TRAIL`, `DATA_GRAVITY`, `DATA_GLOWS`, `DATA_ARROW`, `DATA_3D`, `DATA_SPIN`, `DATA_STICKS`; getters `getItem()`, `getSpeed(): float` (= velocity / 10), `getSize()`, `hasGravity()`, `glows()`, `isArrow()`, `is3D()` (flag or a `BlockItem`), `isRotating()`, `sticksToWalls()` (`is3D() && sticks`), `getTrail()`. Size drives `getDimensions` (`size/10` square, `refreshDimensions` on change). `public int arrowShake` for the renderer.
  - `static final int LIFESPAN = 1200`; package-visible `ticksInGround`, `ticksInAir` for tests.
  - `tick()`: 1.12.2 `onUpdate` without the script tick: fire while flying when `effect == 1`; in-ground check against `inBlockState` at the tile pos (changed block → falls out with damped motion); lifespan in ground/air; block ray (`level.clip`, COLLIDER, `ClipContext.Fluid.NONE`), then the entity sweep (server only; entities whose box grown by 0.3 the segment crosses, nearest wins; the thrower only after 25 ticks in the air); hits on friends/creative are dropped (Task 2 fills the friend rule); nether portal hit → `setAsInsidePortal`-equivalent per the sources, else `onImpact` (Task 2; a stub that removes non-sticking shots and sticks arrows/sticky ones); move; rotation from motion, spin (`pitch -= ticksInAir % 15 * (block ? 10 : 20) * speed`); motion factor 0.95 with accelerate else 1.0, 0.8 in water (bubbles client side); gravity; acceleration; trail particle client side (`ParticleType` map: 1 SMOKE, 2 PORTAL, 3 DUST red, 4 ENCHANTED_HIT, 5 LARGE_SMOKE, 6 WITCH, 7 ENCHANT, 8 CRIT); `applyEffectsFromBlocks()` for `doBlockCollisions`.
  - `addAdditionalSaveData`/`readAdditionalSaveData` with the keys in Global Constraints; an empty `Item` discards the entity on load (1.12.2 `setDead`).
  - `shouldRenderAtSqrDistance`: 1.12.2 `isInRangeToRenderDist` (box size × 4 × 64).

- [ ] **Step 1: Write failing tests.** JUnit `ProjectileMathTest`: `maxBallisticRangeMatches1122` (`maxBallisticRange(1.0, 1.615)` ≈ 26.19 ±0.01; `(0.5, 1.615)` ≈ 7.36 ±0.01; `(0, 1.6) == 0`); `angleIsDirectOrArc` (speed 1, dy 0, horizontal 10: direct < 45 < arc, both > 0); `noSolutionIs45` (speed 0.1, horizontal 100 → 45); `inaccuracy` (60 → 8, 100 → 0, 1 → 20). GameTests (`NpcRangedGameTests`, arena): `projectile_without_gravity_flies_straight` (spawn with a pig as thrower, `pPhysics` false, speed 10, shot along +x level → after 5 ticks y unchanged ±0.01, x advanced ≈ 5); `projectile_with_gravity_drops` (same with gravity → y lower after 5 ticks); `projectile_round_trips` (save/load via `TagValueOutput`/`EntityType.create` like `NpcGameTests.reload`: item, damage, size, velocity, gravity, glows, 3D, spin, sticks, trail, effect, owner UUID equal); `empty_item_projectile_is_discarded_on_load`; `stuck_projectile_despawns_after_lifespan` (arrow shot into a block, wait until `inGround`, set `ticksInGround = LIFESPAN - 2`, removed within 5 ticks).
- [ ] **Step 2: Run** `check.sh` → compile errors/FAIL.
- [ ] **Step 3: Implement** the Interfaces above.
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Add the EntityProjectile entity with 1.12.2 flight`.

---

### Task 2: Projectile impact: damage, friends, knockback, effects, area, sticking, sounds

**Files:**
- Create: `src/main/resources/data/customnpcs/damage_type/npc_projectile.json` and the tag files ruling 2 needs (if accepted)
- Modify: `entity/projectile/EntityProjectile.java`, `registry/NpcDamageTypes.java`, `assets/customnpcs/lang/en_us.json` only if a new death-message key is needed (message id `thrown` reuses vanilla's)
- Test: `NpcRangedGameTests`

**Interfaces:**
- Consumes: Task 1 `EntityProjectile`, `NpcMobEffects.byLegacyId`, `EntityCustomNpc.isFriend`, `FactionChecks.isFriendlyToPlayer`.
- Produces:
  - `NpcDamageTypes.NPC_PROJECTILE` + `npcProjectile(Entity projectile, @Nullable Entity owner): DamageSource` (ruling 2; else `damageSources().thrown(this, owner)`).
  - `EntityProjectile.isFriendOfThrower(Entity hit): boolean` — 1.12.2 `isOnSameTeam` from the thrower NPC: a player its faction is friendly to, its owner (`getOwner()` seam), or an NPC of the same faction (`faction.id` equal). Plus players with `getAbilities().invulnerable` are skipped (1.12.2 `disableDamage`). Such hits are ignored and the shot flies on.
  - `onImpact(HitResult)`: 1.12.2 `onImpact` minus scripts: the hit sound (entity) or ground sound (block) at the projectile when the thrower is an NPC (volume 1, pitch `1.2 / (rand * 0.2 + 0.9)`; the sound id from `DataRanged` strings, empty = none, unknown ids played as a direct `SoundEvent` so resource-pack sounds work); entity hit: damage `max(damage, 0.001)`; on success arrow count +1 for arrows/sticky shots (and discard unless the target is an enderman), knockback per ruling 3, block-break particles (`LevelEvent 2001`) for block items or 8 item particles otherwise, effect 1 sets the target on fire `duration` s, effects ≥ 2 apply `NpcMobEffects` for `duration * 20` ticks at `amplify`; on failure a gravity arrow/sticky shot bounces back (`motion *= -0.1`, yaw + 180, `ticksInAir = 0`). Block hit: arrows/sticky shots stick (tile pos, `inBlockState`, back off 0.05, `inGround`, `arrowShake = 7`, gravity on, `state.entityInside`-equivalent per the sources), block items break-particles, else item particles. `explosiveRadius > 0`: `level.explode(owner or this, x, y, z, radius, effect == 1, ExplosionInteraction.MOB)`, then effect/fire to every living entity within `radius * 2`, `LevelEvent 2002` with the 1.12.2 `getPotionColor` value, discard. Non-arrow, non-sticky shots are discarded after the impact.

- [ ] **Step 1: Write failing tests** (`NpcRangedGameTests`; shooter = an NPC built with `NpcCombatGameTests.npc()`, the shot spawned with `new EntityProjectile(level, npc, item)` + `applyRanged` + `shoot` at the target, no goals needed): `shot_damages_target_by_p_damage` (pig at 6 blocks, `pDamage` 5 → pig health 5 lower, last damage source is the projectile type, attacker = NPC); `shot_passes_through_friends` (same-faction NPC between shooter and a pig → friend health unchanged, pig hit); `shot_knockback_pushes_target` (ruling 3: `pImpact` 2 → pig delta x > 0 along the shot; `pImpact` 0 → ≈ 0); `shot_effect_applies_potion` (`pEffect` 2 → poison on the pig); `shot_effect_fire_ignites` (`pEffect` 1 → pig on fire); `arrow_sticks_in_block` (arrow item at a wall → `inGround`, not removed after 5 ticks); `snowball_breaks_on_block` (non-arrow, not sticky → removed); `area_shot_applies_effect_around` (`pArea` 1, `pEffect` 2 at the ground between two pigs → both poisoned); `zero_damage_shot_still_hits` (`pDamage` 0 with `pEffect` 2 → poison applied).
- [ ] **Step 2: Run** `check.sh` → FAIL.
- [ ] **Step 3: Implement** the Interfaces above.
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Port projectile impact: damage, effects, area and sticking`.

---

### Task 3: Projectile renderer (client)

**Files:**
- Create: `src/main/java/noppes/npcs/client/renderer/ProjectileRenderer.java`, `ProjectileRenderState.java`
- Modify: `client/CustomNpcsClient.java` (`event.registerEntityRenderer(NpcEntities.PROJECTILE.get(), ProjectileRenderer::new)`)
- Test: build + the dedicated GameTest server start (no client classes reachable from common code); visuals go to the manual list.

**Interfaces:**
- Produces: `ProjectileRenderer extends EntityRenderer<EntityProjectile, ProjectileRenderState>`, scale `size / 10`; full-bright light when `glows()`. Arrows (`isArrow()`): the vanilla `ArrowModel` with the normal/tipped/spectral texture by item, yaw/pitch from the entity, `arrowShake` wobble, ×2 scale as 1.12.2. `is3D()`: the item model (`ItemModelResolver`, `ItemDisplayContext.FIXED`) rotated by yaw − 180 and pitch, offset `(0, -0.125, 0.25)`; else a camera-facing sprite like `ThrownItemRenderer` (`ItemDisplayContext.GROUND`). Spin is already in the pitch from Task 1. Look up each API in the sources (`ArrowRenderer`, `TippableArrowRenderer`, `ThrownItemRenderer`, `ItemModelResolver`).

- [ ] **Step 1: Implement** the renderer and register it.
- [ ] **Step 2: Run** `check.sh` → green (the dedicated GameTest server proves no client class leaks).
- [ ] **Step 3: Commit** `Render NPC projectiles as their item`.

---

### Task 4: NPC shooting: ranged tactic branch, burst, `performRangedAttack`

**Files:**
- Create: `src/main/java/noppes/npcs/ai/attack/RangedBurst.java`
- Modify: `ai/attack/AbstractTacticGoal.java`, `ai/attack/NoTacticGoal.java`, `entity/EntityCustomNpc.java` (`aiStep`, new `performRangedAttack`, `shoot`), `entity/data/DataRanged.java` (`getDelayRNG`)
- Test: `src/test/java/noppes/npcs/ai/attack/RangedBurstTest.java`, `src/test/java/noppes/npcs/entity/data/CombatDataTest.java`, `NpcRangedGameTests`

**Interfaces:**
- Consumes: Task 1/2 `EntityProjectile`, `ProjectileMath`.
- Produces:
  - `DataRanged.getDelayRNG(RandomSource): int` — `minDelay + nextInt(maxDelay - minDelay)` when `maxDelay > minDelay`, else `minDelay`.
  - `RangedBurst` (1.12.2 `update()` counters): fields `rangedTick`, `burstCount`, `step`; `void countDown()` (`rangedTick--`, called each tactic tick while ranged); `boolean ready()` (`rangedTick <= 0`, the `tryToCauseDamage` test); `boolean next(int burst, int fireRate, IntSupplier delay, int tickRate)` — one 1.12.2 `update()` step: `step = (step + 1) % tickRate` reset to 0 after a shot; returns false while `rangedTick > step`; `burstCount++ <= burst` → `rangedTick = fireRate`, else `burstCount = 0`, `rangedTick = delay`, `cycleDone = true`; returns `burstCount > 1`. `boolean cycleDone` (the 1.12.2 `hasAttack` after a full burst), `void wait(int ticks)` (the `rangedTick = 5` when out of sight).
  - `AbstractTacticGoal`: `isRanged()` now returns the field set in `tick()`: `!npc.inventory.getWeapon(DataInventory.PROJECTILE).isEmpty() && (DistanceToMelee <= 0 || distance > DistanceToMelee)`. While ranged: `burst.countDown()`, `range = MaxFiringRange`, capped by `ProjectileMath.maxBallisticRange(pSpeed / 10, eyeHeight)` when `pPhysics` (ruling 4) and the cap is > 0. Else the current melee branch. `tryToCauseDamage()` ranged branch (1.12.2): not ready, out of range, or (no sight and `FireIndirect != 2`) → `startRangedAttack = false` (and `burst.wait(5)` when ready but blind); else `startRangedAttack = true`. `public void updateRanged()`: 1.12.2 `update()` — returns (and clears `startRangedAttack`) unless started with a live target and live NPC; on `burst.next(...)` true: indirect = `FireIndirect` 1 → `distance < range / 2`, 2 → `!npc.canSee(target)`; `npc.performRangedAttack(target, indirect)`, `attacked()`, swing main hand; `hasAttack = burst.cycleDone` (consumed by HitAndRun). `resolveTarget()` failing clears `startRangedAttack`.
  - `NoTacticGoal.tick()`: the 1.12.2 ranged branch (in sight and in range → stop moving; else `tryMoveToTarget()`), melee branch unchanged.
  - `EntityCustomNpc.aiStep` (server, `!ai.isAiDisabled()`, not killed): `if (tacticGoal != null) tacticGoal.updateRanged();` every tick, before regen (1.12.2 order).
  - `EntityCustomNpc.performRangedAttack(LivingEntity target, boolean indirect)`: returns when AIDisabled or the projectile slot is empty; `ShotCount` times `shoot(target, accuracy, item, indirect)` then the fire sound at the NPC (volume 2, pitch 1; same sound lookup as Task 2). `shoot(...)`: 1.12.2 `shoot` — aim at the target's `minY + height / 2`; horizontal distance only with gravity; `angle = ProjectileMath.angleForXYZ(...)`; `inaccuracy(accuracy)`; `applyRanged(stats.ranged)`; `addFreshEntity`.

- [ ] **Step 1: Write failing tests.** JUnit `RangedBurstTest` (tickRate 3, delay supplier fixed): `defaultBurstFiresOncePerCycle` (burst 1, fireRate 5, delay 20: drive `countDown()`+`next()` per tick for 200 ticks → shots spaced by at least 20 ticks, `cycleDone` after each shot); `burstThreeFiresThreeShotsFireRateApart` (burst 3, fireRate 5 → groups of 3 shots, inside a group gaps of 5..7, between groups ≥ delay); `waitDelaysTheNextShot`. JUnit `rangedDelayRng` in `CombatDataTest` (min 20 max 40 → values in [20, 40); min == max → min). GameTests: `ranged_npc_shoots_target` (aggressive NPC with an arrow in the projectile slot, `pDamage` 3, survival `TestPlayer` 8 blocks away → an `EntityProjectile` owned by the NPC appears and `player.hits` ≥ 1, NPC stays further than 5 blocks from the player); `shot_count_fires_several` (`ShotCount` 3 → 3 projectiles spawned in the same tick); `no_projectile_item_means_melee` (same NPC without the item walks up and hits, no projectile ever spawned); `no_shot_without_sight` (wall of stone between, `DirectLOS` default, NPC given the target by `setTarget` → no projectile in 60 ticks); `fire_indirect_2_shoots_without_sight` (same with `FireIndirect` 2 and `DirectLOS` 3 (NONE) so it keeps the target → a projectile appears); `ai_disabled_never_shoots` (`setTarget` refused anyway; call `performRangedAttack` directly → no projectile); `killed_npc_never_shoots` (kill a shooting NPC → no new projectile after the killed flag); `out_of_range_walks_closer` (`MaxFiringRange` 5, player at 12 → the NPC moves toward the player before the first shot).
- [ ] **Step 2: Run** `check.sh` → FAIL.
- [ ] **Step 3: Implement** the Interfaces above.
- [ ] **Step 4: Run** `check.sh` → green. Existing tactic GameTests must stay green (they have no projectile item, so `isRanged()` stays false).
- [ ] **Step 5: Commit** `Port NPC ranged attacks and burst fire`.

---

### Task 5: Deferred 2b-3 minors that ranged touches

**Files:**
- Create: damage-type tag files under `src/main/resources/data/minecraft/tags/damage_type/` (and `neoforge` if listed)
- Modify: `ai/CombatHandler.java` (`canDamage`)
- Test: `NpcDeathGameTests` or `NpcRangedGameTests`

**Interfaces:**
- `customnpcs:npc` joins every damage-type tag that lists `minecraft:mob_attack` in 1.21.11 (read `VanillaDamageTypeTagsProvider` / the NeoForge tag providers in the sources to get the list; e.g. `#minecraft:panic_causes` if it is there), so hit animals and villagers panic. `customnpcs:npc_projectile` (ruling 2) joins the tags `minecraft:thrown` is in.
- `CombatHandler.canDamage` non-living branch: `npc.invulnerableTime > 10` (the window 2b-3 Task 2 writes is `max/2 + 10`, so this resists for `max/2` ticks after the last hit, `MaxHurtResistantTime` 0 never).

- [ ] **Step 1: Write failing tests.** `npc_hit_makes_pig_panic` (NPC `doHurtTarget` on a pig → the pig's panic goal runs / `pig.isPanicking()` or its brain/goal per the sources within 5 ticks); `non_living_hits_respect_max_hurt_time` (`MaxHurtResistantTime` 4: a non-living hit of 2, a second equal hit 3 ticks later → refused, a third 6 ticks after the first → accepted). Skip a test if the tag list has no entry that can be observed; ledger it.
- [ ] **Step 2: Run** `check.sh` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Tag the NPC damage types and fix the non-living hurt window`.

---

### Task 6: 2b-4 exit tests and docs

**Files:**
- Modify: `gametest/NpcRangedGameTests.java`, `docs/PORTING_PLAN.md`, the ledger
- Test: `NpcRangedGameTests`

- [ ] **Step 1: Write the exit tests.** `exit_ranged_npc_shoots_then_switches_to_melee` (aggressive NPC, arrow in the projectile slot, `DistanceToMelee` 4, `MeleeStrength` 2, `pDamage` 3, player 10 blocks away: first the player is hit by a projectile (last damage source is the projectile type), then the player is moved to 2 blocks and is hit in melee (`customnpcs:npc`), then moved back to 10 and is shot again); `exit_default_npc_never_shoots` (default NPC with a player at 6 → no projectile, no hit in 100 ticks).
- [ ] **Step 2: Run** `check.sh` → green (acceptance checks over finished behaviour; a RED phase is not expected, ledger it).
- [ ] **Step 3: Update docs.** PORTING_PLAN 2b-4 ✅ paragraph (what was ported, the rulings, the deferred/not-ported list), remove 2b-4 from "Still owed by 2b", append the 2b-4 runClient checks to the owed line (projectile render: arrow model, 3D item vs flat sprite, spin, glow, size; stuck arrows wobble; trail particles; fire/hit/ground sounds; explosion), close stage 2b if nothing but the 2b-1 minors and manual checks remains.
- [ ] **Step 4: Run** the GameTests 3 times (flake check) and commit `Finish stage 2b-4: exit tests and porting plan`.

After Task 6: one fresh Opus reviewer on `313c28c..HEAD`, one fix pass for Critical/Important (re-graded by player effect first), minors to the ledger as deferred, docs updated, commit.
