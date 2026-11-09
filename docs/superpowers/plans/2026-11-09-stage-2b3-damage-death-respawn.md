# Stage 2b-3: Damage, Death and Respawn Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An NPC takes damage the 1.12.2 way (resistances, blocking, potion immunity, cobwebs, hurt-resistance time), regenerates and burns in the sun, and on death lies as a killed body (or vanishes), drops its loot per `DataInventory`/`LootMode` (ground, killer's feet, corpse loot opened with the vanilla chest menu), gives XP, and respawns per `SpawnCycle`/`RespawnTime`.

**Architecture:** Behaviour lives in `EntityCustomNpc` overrides (`hurtServer`, `knockback`, `canBeAffected`, `makeStuckInBlock`, `die`, `dropAllDeathLoot`, `tickDeath`, `interact`, `getDefaultDimensions`, `isPickable`) plus a `reset()` method. Pure maths (resistance, block chance, respawn rule, loot rolls and split) sits in small static helpers under `noppes.npcs.entity.combat` with JUnit tests; behaviour is proved by GameTests in a new `NpcDeathGameTests` class (arena, plus noon/midnight environments). The killed state is a synced flag, so the client renders the vanilla death tilt and hides the body when asked.

**Tech Stack:** NeoForge 21.11.48, Minecraft 1.21.11 (Parchment), ModDevGradle 2.0.148, Java 21, JUnit 5, registry-based GameTests.

**Spec:** `docs/superpowers/specs/2026-11-08-stage-2b-combat-design.md` (slice 2b-3: goal 6 incl. corpse loot; goal 8 tests for it). Owed list: `docs/PORTING_PLAN.md` "Still owed by 2b".

## Global Constraints

- Source of truth: `/home/andre/Documents/CustomNPCs-Unofficial` master (read-only); paths below are under `src/main/java/noppes/npcs/` there. Main sources: `entity/EntityNPCInterface.java` (`attackEntityFrom` 436, `customAttackEntityFrom` 512, `canBlockDamageSource` 385, `onDeath` 1163, `onDeathUpdate` 1249, `onLivingUpdate` 1265, `reset` 1667, `setDead` 1880, `knockBack` 1121, `isPotionApplicable` 1097, `setInWeb` 1914), `entity/data/DataInventory.java` (`createDrops` 495, `dropStuff` 605, `getExpRNG` 198, `load` 283), `entity/data/DropSet.java` (`createMCLoot` 143), `entity/data/Resistances.java` (`applyResistance`), `ScriptPlayerEventHandler.java:359` (corpse loot right-click). Where this plan and that code disagree, the code wins unless a user ruling says otherwise; ledger the deviation as a `Ruling:` line with its cost if wrong.
- User rulings from 2b-2 stay in force: 0-damage hits never provoke, AIDisabled NPCs never take a target, AttackInvisible, DirectLOS.
- Only code from that repo (CC BY-NC 3.0) and the NeoForge MDK may be copied. No decompiled jars, no CannibalVox code. Check every 1.21.11 API in `build/moddev/artifacts/neoforge-21.11.48-sources.jar`, extracted into the scratchpad, never from memory.
- New NBT keys: `KilledTime` (long, top level, as 1.12.2 `writeEntityToNBT`) and `DeadLoot` (ruling 5). No renamed keys.
- A freshly placed default NPC must still stand still and be harmless; it now also regenerates 1 HP/s out of combat, blocks 2 % of frontal hits and respawns 20 s after death (all 1.12.2 defaults).
- Client-only classes only under `noppes.npcs.client`. No mixins, no access transformers.
- Every task: `set -o pipefail`, long output redirected to a file in the ledger dir and only its tail read. Each task ends with `.superpowers/sdd/2026-11-09-stage-2b3-damage-death-respawn/check.sh` green, a ledger line, and a local commit on `neoforge-1.21.11`. **Do not push.**
- Existing tests that hit an NPC and assert damage must set `ChanceBlockDamage` 0 (Task 2) and `HealthRegen` 0 where they wait more than 20 ticks (Task 3); that is a test fix, not a behaviour change. A test that starts passing in its RED run must be checked for a wrong reason (e.g. the NPC killed the mock player) before it counts.

### Rulings (confirmed by the human partner, 2026-11-09)

1. **Respawn clock is real time** (1.12.2 `killedTime = respawnTime * 1000 + System.currentTimeMillis()`, saved as `KilledTime`): a body whose time ran out while the server was off respawns on load.
2. **Right-clicking the killed body opens its loot** through vanilla entity interaction; the body stays pickable unless `HideBodyWhenKilled` (1.12.2 cast its own look ray on `RightClickBlock`).
3. **XP split among players uses the sum of their damage** (fixes 1.12.2 `totalDamageOnlyPlayers = damage`).
4. **`doMobLoot` is ignored** (1.12.2); ground drops still go through NeoForge `LivingDropsEvent`.
5. **Corpse loot is saved** (player experience; 1.12.2 kept it in memory only and lost it on unload): key `DeadLoot` = `{Shared?: [items], Players: [{UUID: int[4], Items: [items]}]}`, items as `{Slot:byte, <ItemStack>}` like `Weapons`. Per-player loot is keyed by player UUID, so it survives a relog. Cleared on respawn.
6. **Drop extras stay data only** (player experience: they only come from 1.12.2 saves, store 1.12.2 numeric enchant ids / attribute names / item-NBT paths, and nothing in 1.21 can author them until the stage 4 drop editor sets their 1.21 format): `Availability`, `EnchantSettings`, `AttributeSettings`, `TagSettings` round-trip but are not applied. Amount, damage-to-item, chance and `TiedToLevel` are applied.
7. **The loot split is fair** (player experience, replaces 1.12.2's ascending-threat order and `round(total / own * items)`): aggressors sorted by descending damage value, each gets `floor(items * own / total)`, the remainder goes to the top one.

## Review Focus

1. **Killed NPC across save/unload:** stays killed, keeps its respawn time, never drops twice. → Task 4 `killed_state_survives_reload`.
2. **Hits on a body:** players, arrows, NPCs and monsters neither damage, re-kill nor target a killed NPC. → Task 4 `killed_npc_refuses_damage_and_is_not_targeted`.
3. **Death with no attacker** (`/kill`, void, fall): ground drops still fall, corpse loot is shared, `LootMode` true gives no XP (1.12.2). → Task 5 `kill_without_attacker_gives_shared_loot`.
4. **Respawn restores everything and can repeat:** health, target, `Attacking`, fire, effects, aggressors, start position, goals; a second death drops and respawns again (vanilla `dead` flag cleared). → Task 4 `respawned_npc_can_die_again`.
5. **Blocked hits:** deal 0, return false, still provoke (1.12.2 sets the target before blocking) and still record an aggressor. → Task 2 `blocked_hit_provokes_but_deals_no_damage`.

---

### Task 1: `customnpcs:npc` damage type, resistances, hurtServer cleanup

**Files:**
- Create: `src/main/resources/data/customnpcs/damage_type/npc.json`, `src/main/java/noppes/npcs/registry/NpcDamageTypes.java`, `src/main/java/noppes/npcs/gametest/NpcDeathGameTests.java`
- Modify: `entity/data/Resistances.java`, `entity/EntityCustomNpc.java` (`doHurtTarget`, `hurtServer`, `knockback`), `gametest/NpcGameTests.java` (register the new class), `assets/customnpcs/lang/en_us.json`
- Test: `src/test/java/noppes/npcs/entity/data/CombatDataTest.java`, `NpcDeathGameTests`

**Interfaces:**
- Produces:
  - `NpcDamageTypes.NPC: ResourceKey<DamageType>` (`customnpcs:npc`); `NpcDamageTypes.npc(Entity attacker): DamageSource` built from the level's registry.
  - `npc.json`: `{"message_id": "npc", "scaling": "never", "exhaustion": 0.1}` (1.12.2 `NpcDamageSource("npc")`, `isDifficultyScaled` false). Lang: `"death.attack.npc": "%1$s was killed by %2$s"` (1.12.2 lang), plus `"death.attack.npc.player"` with the same text.
  - `Resistances.apply(String msgId, boolean projectile, float damage): float` — 1.12.2 `applyResistance`: `arrow`/`thrown`/projectile → `arrow`; `player`/`mob` → `mob`; `explosion`/`explosion.player` → `explosion`; else the msgId's own entry; multiply by `2 - value`; no entry → unchanged.
  - `NpcDeathGameTests` with `FUNCTIONS` (arena, default env), `NOON` and `MIDNIGHT` registers (Task 3/4 fill them); `NpcGameTests.registerInstances` registers environments `customnpcs:noon` = `AllOf(TimeOfDay(6000), Weather(CLEAR))` and `customnpcs:midnight` = `AllOf(TimeOfDay(18000), Weather(CLEAR))`.

- [ ] **Step 1: Write failing tests.** JUnit `resistanceApplyFollows1122Aliases`: arrow 2 → `apply("arrow",false,10)==0`, `apply("magic",true,10)==0` (projectile flag), `apply("thrown",false,10)==0`; mob 0 → `apply("player",false,5)==10`, `apply("mob",false,5)==10`; explosion 1.5 → `apply("explosion.player",false,10)==5`; `set("npc",2)` → `apply("npc",false,10)==0`; `apply("lava",false,7)==7`. GameTests: `npc_melee_uses_npc_damage_type` (NPC `doHurtTarget` on a pig → `pig.getLastDamageSource().is(NpcDamageTypes.NPC)`); `arrow_resistance_negates_projectile_damage` (NPC faction 1, ChanceBlockDamage 0, resistance arrow 2, hurt by `damageSources().source(DamageTypes.ARROW, pig)` for 5 → health stays 20); `knockback_resistance_two_cancels_knockback` (resistance knockback 2, `npc.knockback(0.4, 1, 0)` → delta movement x == 0).
- [ ] **Step 2: Run** `check.sh` → the four tests FAIL (methods/type missing).
- [ ] **Step 3: Implement.** Melee uses `NpcDamageTypes.npc(this)`. In `hurtServer`, right after the inWall check and before `combat.canDamage`: void reset hook placeholder (Task 4) and `amount = stats.resistances.apply(source.getMsgId(), source.is(DamageTypeTags.IS_PROJECTILE), amount)`. Override `knockback(double strength, double x, double z)` → `super.knockback(strength * (2 - resistances.get("knockback")), x, z)`. Pick up the two 2b-2 deferred minors in the same method: `zeroDamageHit` is saved and restored in the `finally` (not reset to false), and the creative/no-attacker early path sets `zeroDamageHit` too (a creative 0-damage hit records no aggressor).
- [ ] **Step 4: Run** `check.sh` → all green. Existing melee tests on players may change: NPC hits are no longer difficulty-scaled; fix expected values only if they assert amounts (ledger it).
- [ ] **Step 5: Commit** `Add the customnpcs:npc damage type and apply resistances`.

---

### Task 2: Intake rules: blocking, potion immunity, cobweb, hurt-resistance time

**Files:**
- Create: `src/main/java/noppes/npcs/entity/combat/NpcBlocking.java`
- Modify: `entity/EntityCustomNpc.java`, `ai/CombatHandler.java` (`canDamage`)
- Test: `src/test/java/noppes/npcs/entity/combat/NpcBlockingTest.java`, `NpcDeathGameTests`, existing combat GameTests that assert damage (set `ChanceBlockDamage` 0)

**Interfaces:**
- Produces:
  - `NpcBlocking.side(Vec3 npcPos, float npcYRot, Vec3 npcLook, Vec3 sourcePos): int` — 1.12.2: 0 behind (`dot(horizontal(npc - source).normalize(), look) >= 0`), else `angle = yaw(npc→source) - yRot` (raw, via `NpcMath.yawPitch`), `angle < 180` → 1 (right), else 2 (left).
  - `NpcBlocking.chance(float chanceBlockDamage, int side, boolean hasProjectile, ItemStack right, ItemStack left): float` — 1.12.2 table: `c = pct/100`; side 0 or c <= 0 → 0; projectile slot filled → `c/3`; right side: sword (`ItemTags.SWORDS`) `max(c*1.3333, 0.25)`, shield (`DataComponents.BLOCKS_ATTACKS`) `max(c*2, 0.75)`; left side: sword `max(c*1.1667, 0.1)`, shield `max(c*1.75, 0.5)`.
  - `EntityCustomNpc.rollBlock(DamageSource): boolean` — false if `source.is(DamageTypeTags.BYPASSES_ARMOR)` or no `getSourcePosition()`; else `chance >= random.nextFloat()`.
- Behaviour in `hurtServer` (after the target/defence logic, before `super.hurtServer`): if `amount > 0 && rollBlock(source)`: `amount = 0`, `broadcastEntityEvent(this, 29)` (shield sound), knock a non-projectile living attacker back `attacker.knockback(0.5, getX() - attacker.getX(), getZ() - attacker.getZ())` (1.12.2 `blockUsingShield`), run vanilla with 0 (aggressor still recorded: `zeroDamageHit` is computed from the pre-block amount), return `false`.
- `canBeAffected(MobEffectInstance)`: false when `PotionImmune`, or `CreatureType` 2 (arthropod) and the effect is poison; else super.
- `makeStuckInBlock(BlockState, Vec3)`: ignored for `Blocks.COBWEB` when `IgnoreCobweb`.
- Hurt-resistance time (2b-2 deferred minor, 1.12.2 `customAttackEntityFrom` uses `MaxHurtResistantTime`): after a hit that went through, set `invulnerableTime = max/2 + 10`, so vanilla's fixed `> 10` test resists for exactly `max/2` ticks (0 → never). `CombatHandler.canDamage` keeps its rule.

- [ ] **Step 1: Write failing tests.** JUnit `NpcBlockingTest`: `behindIsSideZero` (source behind the look → 0), `frontIsRightOrLeft` (source ahead → 1 or 2), `chanceTable` (2 %, empty hands → 0.02; right sword → 0.25; right shield → 0.75; left sword → 0.1; left shield → 0.5; 60 % right sword → 0.8; projectile filled → 0.02/3; side 0 → 0). GameTests: `blocked_hit_provokes_but_deals_no_damage` (faction 1, ChanceBlockDamage 100, player in front hits for 4 → `hurtServer` false, health 20, target == player, aggressor recorded); `hit_from_behind_is_never_blocked` (ChanceBlockDamage 100, player behind → health 16); `potion_immune_refuses_effects` (poison not applied; without flag applied); `arthropod_is_poison_immune` (CreatureType 2: poison refused, slowness applied); `ignore_cobweb_walks_through` (`makeStuckInBlock(COBWEB)` leaves `stuckSpeedMultiplier` zero vs non-zero without the flag); `max_hurt_resistant_time_zero_allows_every_hit` (MaxHurtResistantTime 0, two non-living hits of 2 in the same tick → health 16).
- [ ] **Step 2: Run** `check.sh` → FAIL.
- [ ] **Step 3: Implement** the Interfaces above. Set `ChanceBlockDamage` 0 in every existing GameTest that asserts NPC health after a hit.
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Port damage blocking, potion immunity, cobweb and hurt time`.

---

### Task 3: Regeneration and burning in the sun

**Files:**
- Modify: `entity/EntityCustomNpc.java` (`aiStep`), `gametest/NpcDeathGameTests.java`
- Test: `NpcDeathGameTests` (default and `NOON` registers)

**Interfaces:**
- Consumes: `isKilled()` (still the seam until Task 4).
- Behaviour (1.12.2 `onLivingUpdate`): every 20 ticks, server side, `!AIDisabled && !isKilled() && health < max`: `heal(HealthRegen)` when not attacking, `heal(CombatRegen)` when attacking, and a `HAPPY_VILLAGER` particle (1.12.2 `ShowHealingParticles` default true; no config yet). Every tick, server side: `BurnInSun && level.isBrightOutside()`, `f = getLightLevelDependentMagicValue()`, `f > 0.5 && random.nextFloat() * 30 < (f - 0.4) * 2 && level.canSeeSky(blockPosition())` → `igniteForSeconds(8)` (no rain/killed check, as 1.12.2).

- [ ] **Step 1: Write failing tests.** `health_regen_heals_out_of_combat` (health 10, HealthRegen 2 → 14 within 45 ticks, never above max); `combat_regen_heals_in_combat` (HealthRegen 0, CombatRegen 3, aggressive NPC with a pig target held by MoveSpeed 0 → health rises while `isAttacking()`); `no_regen_when_ai_disabled` (AIDisabled, health 10 → still 10 after 60 ticks); NOON: `burn_in_sun_ignites_at_noon` (BurnInSun → `isOnFire()` within 300 ticks); `no_burn_without_flag` (300 ticks, never on fire); `no_burn_under_roof` (stone slab over the NPC → never on fire).
- [ ] **Step 2: Run** `check.sh` → FAIL. Check the `no_*` tests fail or pass for the right reason (they are guards; note them in the ledger).
- [ ] **Step 3: Implement.** Set `HealthRegen` 0 in existing GameTests whose health assertions span more than 20 ticks.
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Port health and combat regen and burning in the sun`.

---

### Task 4: The killed state, respawn and `reset()`

**Files:**
- Create: `src/main/java/noppes/npcs/entity/combat/NpcRespawn.java`
- Modify: `entity/EntityCustomNpc.java`, `client/renderer/NpcRenderer.java`
- Test: `src/test/java/noppes/npcs/entity/combat/NpcRespawnTest.java`, `NpcDeathGameTests` (default, `NOON`, `MIDNIGHT`)

**Interfaces:**
- Produces:
  - Synced `DATA_KILLED` and `DATA_HIDE_BODY` (from `HideBodyWhenKilled`, set in `applyStats`); `isKilled()` reads `DATA_KILLED` (replaces the 2b-2 seam everywhere it is used).
  - `NpcRespawn.shouldRespawn(int spawnCycle, long killedTime, long now, boolean day): boolean` — `killedTime < now && (cycle 0 || cycle 1 && day || cycle 2 && !day)`; cycles 3 and 4 never.
  - `EntityCustomNpc.reset(): void` — 1.12.2 `reset()` for what exists: `dead = false`, `deathTime = 0`, `killedTime = 0`, `DATA_KILLED` false, full health, sprint off, `aiOwnerNpc = null`, `combat.reset()`, target and last-hurt-by cleared, fire and effects cleared, navigation stopped, delta movement zero, `ai.setMovingPos(0)`, pose `STANDING`, `refreshDimensions()`, goals dirty; if `ReturnToStart` and no owner and not a passenger, teleported to the start position (cross-dimension `HomeDimensionId` is a later stage; ledger it).
  - `KilledTime` saved/loaded (long, top level).
- Behaviour:
  - `die(source)`: 1.12.2 `onDeath` prelude (sprint off, navigation stop, `clearFire`, `removeAllEffects`) then super (drops come in Task 5). `dropExperience` is a no-op (the NPC pays XP itself).
  - `aiStep`, server: `health <= 0 && !isKilled()` → effects cleared, `DATA_KILLED` true, goals dirty, `refreshDimensions()`; `health > 0 && isKilled()` → `reset()` (1.12.2 `wasKilled` check).
  - `tickDeath()`: client → `deathTime = min(deathTime + 1, 100)`. Server, cycle 3/4 → super (removed after 20 ticks). Server, cycles 0–2: `deathTime` capped at 100; first tick sets `killedTime = now + RespawnTime * 1000` if `<= 0` (1.12.2 `setDead`), then `reset()` when `shouldRespawn(cycle, killedTime, System.currentTimeMillis(), level.isBrightOutside())`.
  - `rebuildGoals()`: a killed NPC gets no goals at all (1.12.2 returns before adding any).
  - `hurtServer`: `source.is(DamageTypes.FELL_OUT_OF_WORLD) && isKilled()` → `reset()` first (1.12.2), then the normal path.
  - `getDefaultDimensions(pose)`: killed → width `/0.75`, height `/4.75` (1.12.2 `updateHitbox`); `isPickable()`: false when killed and hiding the body.
  - `removeWhenFarAway` → `SpawnCycle == 4`; `requiresCustomPersistence` → `SpawnCycle != 4` (1.12.2 `canDespawn`).
  - Client: `onSyncedDataUpdated(DATA_KILLED)` → `deathTime = 0`, `refreshDimensions()` (1.12.2 client `wasKilled` reset, so a respawned NPC stops rendering red and tilted). `NpcRenderer.shouldRender` → false when killed, hiding the body and `deathTime > 20`. The tilt and red tint are vanilla's, as in 1.12.2.

- [ ] **Step 1: Write failing tests.** JUnit `NpcRespawnTest`: cycle 0 respawns only after `killedTime`; cycle 1 only by day; cycle 2 only by night; cycles 3 and 4 never; `killedTime == now` does not respawn (strict). GameTests (all NPCs faction 1, ChanceBlockDamage 0, HealthRegen 0): `killed_npc_stays_as_body` (killed by a player; after 40 ticks: not removed, `isKilled()`, `!isAlive()`, no goals running, no target); `killed_npc_refuses_damage_and_is_not_targeted` (player hit → false; an aggressive faction-2 NPC nearby never targets it; health stays 0); `respawn_after_respawn_time` (RespawnTime 0, NPC moved 3 blocks from start before death → respawns at start with full health, not killed, `deathTime == 0`); `respawn_waits_for_respawn_time` (RespawnTime 5 → still killed after 20 ticks); `respawned_npc_can_die_again` (RespawnTime 0; die, respawn, die again → killed again, then respawns again; `Attacking` false and aggressors empty after each reset); `spawn_cycle_never_removes_body` (cycle 3 → removed within 30 ticks); `spawn_cycle_natural_removes_body_and_despawns` (cycle 4 → `removeWhenFarAway(100)` true before death; removed within 30 ticks); `void_damage_resets_killed_npc`; `hide_body_is_not_pickable` (hidden → `isPickable()` false; not hidden → true); `killed_hitbox_is_lying` (killed bbox height < 0.5); `killed_state_survives_reload` (RespawnTime 5: reload a killed NPC → still killed, `KilledTime` kept, respawns once the time passes, and its drops are not rolled again); NOON: `spawn_cycle_day_respawns_by_day`, `spawn_cycle_night_stays_killed_by_day` (60 ticks); MIDNIGHT: `spawn_cycle_night_respawns_by_night`, `spawn_cycle_day_stays_killed_by_night`.
- [ ] **Step 2: Run** `check.sh` → FAIL (removed after 20 ticks, no respawn).
- [ ] **Step 3: Implement** the Interfaces and Behaviour above.
- [ ] **Step 4: Run** `check.sh` → green; re-run GameTests once more (real-time respawn).
- [ ] **Step 5: Commit** `Port the killed state, respawn cycles and reset`.

---

### Task 5: Drops, XP and corpse loot

**Files:**
- Create: `src/main/java/noppes/npcs/entity/combat/NpcLoot.java`, `src/main/java/noppes/npcs/entity/combat/DeadLoot.java`
- Modify: `entity/EntityCustomNpc.java` (`dropAllDeathLoot`, `interact`, `reset`), `entity/data/DataInventory.java` (legacy load, `Slot`), `entity/data/DropSet.java` (`createLoot`), `assets/customnpcs/lang/en_us.json`
- Test: `src/test/java/noppes/npcs/entity/combat/NpcLootTest.java`, `CombatDataTest` (legacy shapes), `NpcDeathGameTests`

**Interfaces:**
- Produces:
  - `NpcLoot.baseChance(double luckSum, int luckCount, double lootingSum, int lootingCount): double` — 1.12.2 `onDeath`: `1.0`; if `luckCount > 0 && luckSum > 0`: `l = luckSum / luckCount; += l*l*-0.005555 + l*0.255555`; if `lootingCount > 0 && lootingSum > 0`: `e = lootingSum / lootingCount; += e*e*0.000555 + e*0.019444`. (Luck from `Attributes.LUCK` when present; looting = level of `Enchantments.LOOTING` on the main hand, counted when either hand's item is enchanted.)
  - `NpcLoot.passes(double chance, double baseChance, double roll): boolean` — `c = chance * baseChance / 100; c >= 1 || c >= roll`.
  - `NpcLoot.amount(int[] amount, boolean tiedToLevel, int level, double roll): int` and `NpcLoot.itemDamage(float damage, int maxDamage, boolean tiedToLevel, int level, double roll): int` — 1.12.2 `createMCLoot` (`MaxLv` = `DataStats.MAX_LEVEL`).
  - `NpcLoot.split(List<Double> valuesDescending, int items): int[]` — items per aggressor (ruling 7).
  - `DropSet.createLoot(RandomSource, int npcLevel): ItemStack`.
  - `DeadLoot`: `@Nullable SimpleContainer shared`, `Map<UUID, SimpleContainer> perPlayer`; `containerFor(Player): @Nullable SimpleContainer` (shared first, else the player's); containers sized `max(9, ceil(n/9)*9)`, at most 54 stacks, identical stacks merged (1.12.2 `mergeItemStacks`). Held in `EntityCustomNpc.deadLoot`, saved/loaded as `DeadLoot` (ruling 5), cleared by `reset()` and at the next death.
  - `EntityCustomNpc.interact(Player, InteractionHand)`: while killed, main hand, server: a container for the player → `player.openMenu(new SimpleMenuProvider((id, inv, p) -> new ChestMenu(MenuType.GENERIC_9xN, id, inv, container, rows), Component.translatable("container.customnpcs.npc_loot")))`, `SUCCESS`; otherwise `PASS`. Lang `"container.customnpcs.npc_loot": "NPC Loot"`.
- Behaviour, `dropAllDeathLoot(level, source)` replaced (1.12.2 `onDeath` + `dropStuff`), using `combat.aggressors` and `combat.onlyPlayers`:
  - LootMode 0 → item entities at the NPC (`y + eyeHeight - 0.3`, pickup delay 40, thrown outwards when more than 7), captured and passed through `CommonHooks.onLivingDrops`.
  - LootMode 1 → per attacker: a player gets the stack straight into the inventory (pickup sound, `take`), leftovers drop at the NPC with pickup delay 2 and the player as target; a non-player attacker gets it spawned at its position; no attacker → at the NPC.
  - LootMode 2 → no player aggressor: one shared container; otherwise one container per player aggressor (only players, as 1.12.2 `lootType != 2`).
  - XP = `MinExp + nextInt(MaxExp - MinExp)` when `MaxExp > MinExp` (1.12.2 `getExpRNG`, upper bound exclusive). `LootMode` false → orbs at the NPC; true → each player aggressor gets `xp * damage / sum of player damage` at their position (ruling 3); no players → no XP.
  - `DataInventory.load`: a `DropChance` list turns the old `NpcInv` items into drops (chance from `{Slot, Integer}`, amount = stack count, entries with chance <= 0 skipped), 2b-1 deferred minor; item `Slot` read as int when int, `& 0xFF` only when byte (2b-1 deferred minor).

- [ ] **Step 1: Write failing tests.** JUnit `NpcLootTest`: `baseChanceWithoutAggressorsIsOne`, `luckOneAddsAQuarter` (≈1.25), `lootingTenAddsAQuarter` (≈1.25), `negativeLuckIgnored`, `passesUsesBaseChance` (50 % × 2.0 always passes; 50 % × 1.0 with roll 0.6 fails), `amountTiedToLevel` (`{1,9}`, level 45 → 9; level 0 → 1), `splitSolePlayerGetsAll`, `splitIsProportional` (`[30,10]`, 4 items → `[3,1]`), `splitRemainderToTop` (`[10,10,10]`, 4 items → `[2,1,1]`). JUnit `legacyNpcInvWithDropChanceLoads` (two items, chances 50 and 0 → one drop, chance 50, amount = count) and `intSlotIsNotMasked` (`Slot:300` int → slot 300). GameTests (faction 1, ChanceBlockDamage 0): `ground_drop_falls_at_npc` (drop chance 100 LootMode 0 → item entity within 3 blocks); `killer_feet_drop_goes_to_player` (LootMode 1, killed by a `TestPlayer` → item in the player's inventory); `corpse_loot_opens_for_killer` (LootMode 2, killed by `makeMockServerPlayerInLevel()` → `interact` SUCCESS, `containerMenu` is a `ChestMenu` holding the item; player removed from the list afterwards); `corpse_loot_refused_for_other_player` (second `TestPlayer` → `interact` PASS, `deadLoot.containerFor` null); `kill_without_attacker_gives_shared_loot` (generic damage → shared container, ground drop present, LootMode true → no orbs); `xp_drops_at_npc_without_loot_mode` (MinExp 10, MaxExp 11, LootMode false → orbs within 2 blocks of the NPC summing 10); `xp_goes_to_player_with_loot_mode` (LootMode true → orbs at the player summing 10); `respawn_clears_corpse_loot`; `corpse_loot_survives_reload` (reload a looted-not-emptied body → the killer's container still holds the item). JUnit `passesUsesBaseChance` also covers the smallest chance: `passes(0.0001, 1.0, 0.5)` false.
- [ ] **Step 2: Run** `check.sh` → FAIL.
- [ ] **Step 3: Implement** the Interfaces and Behaviour above.
- [ ] **Step 4: Run** `check.sh` → green.
- [ ] **Step 5: Commit** `Port NPC drops, XP and corpse loot`.

---

### Task 6: Exit check, docs and review

**Files:**
- Modify: `gametest/NpcDeathGameTests.java`, `docs/PORTING_PLAN.md`
- Ledger: `.superpowers/sdd/2026-11-09-stage-2b3-damage-death-respawn/progress.md`

- [ ] **Step 1: Exit GameTest** `exit_kill_loot_xp_respawn`: an aggressive faction-2 NPC (RespawnTime 1, a LootMode 0 drop, MinExp 5 MaxExp 6, LootMode false) is killed by a `TestPlayer` → item on the ground, XP orbs summing 5, body stays killed, then respawns with full health at its start. Plus `exit_default_npc_schedules_respawn` (a default NPC killed by generic damage: killed, and `KilledTime - now` within 19000..20000 ms; 20 s does not fit in a 400-tick test).
- [ ] **Step 2: Run** `check.sh` three times → green each time; record counts (JUnit and GameTests) in the ledger.
- [ ] **Step 3: Review.** One fresh Opus reviewer on `ca4662f..HEAD` (diff saved to the ledger dir). One fix pass for Critical/Important (TDD, RED first); Minors go to the ledger as deferred.
- [ ] **Step 4: Docs.** `docs/PORTING_PLAN.md`: mark 2b-3 ✅ with a summary like the 2b-2 entry (rulings included), move the picked-up minors off the deferred lists, keep 2b-4 owed.
- [ ] **Step 5: Commit** `Finish stage 2b-3` and hand the runClient manual check list to the human partner: killed body tilts over and stays red-tinted, hides after 1 s with `HideBodyWhenKilled`, stands up clean on respawn; right-click on a body opens a chest screen with the loot; XP orbs fly to the player; sun-burning NPC catches fire at noon; blocked hit plays the shield sound.
