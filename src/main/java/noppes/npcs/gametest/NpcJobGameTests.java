package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.ai.NpcJobGoal;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.clone.LegacyCloneUpgrader;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.roles.JobGuard;
import noppes.npcs.roles.JobHealer;
import noppes.npcs.roles.JobInterface;
import noppes.npcs.roles.JobType;
import noppes.npcs.util.LegacyEntityNames;
import noppes.npcs.util.NpcLines;

/** Stage 2d-6: the job framework, NPC lines and the jobs' kept 1.12.2 data. Run in the 33x33 arena. */
public final class NpcJobGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static final String FIXTURE = "/data/customnpcs/gametest_fixture/jobs/";

    static {
        FUNCTIONS.register("job_none_by_default", () -> NpcJobGameTests::jobNoneByDefault);
        FUNCTIONS.register("job_goal_needs_ai_enabled", () -> NpcJobGameTests::jobGoalNeedsAiEnabled);
        FUNCTIONS.register("bard_keys_round_trip", () -> NpcJobGameTests::bardKeysRoundTrip);
        FUNCTIONS.register("puppet_and_builder_keys_kept", () -> NpcJobGameTests::puppetAndBuilderKeysKept);
        FUNCTIONS.register("unported_job_keys_kept", () -> NpcJobGameTests::unportedJobKeysKept);
        FUNCTIONS.register("job_change_resets_and_drops_old_keys", () -> NpcJobGameTests::jobChangeResetsAndDropsOldKeys);
        FUNCTIONS.register("job_hooks_follow_npc_life", () -> NpcJobGameTests::jobHooksFollowNpcLife);
        FUNCTIONS.register("npc_says_line_to_player", () -> NpcJobGameTests::npcSaysLineToPlayer);
        FUNCTIONS.register("legacy_clone_job_items_upgraded", () -> NpcJobGameTests::legacyCloneJobItemsUpgraded);
        FUNCTIONS.register("legacy_job_holding_and_spawner_entries_upgraded",
                () -> NpcJobGameTests::legacyJobHoldingAndSpawnerEntriesUpgraded);
        FUNCTIONS.register("legacy_entity_names_all_resolve", () -> NpcJobGameTests::legacyEntityNamesAllResolve);
        FUNCTIONS.register("guard_attacks_listed_zombie", () -> NpcJobGameTests::guardAttacksListedZombie);
        FUNCTIONS.register("guard_accepts_entity_ids", () -> NpcJobGameTests::guardAcceptsEntityIds);
        FUNCTIONS.register("guard_ignores_unlisted", () -> NpcJobGameTests::guardIgnoresUnlisted);
        FUNCTIONS.register("guard_never_targets_players_or_npcs", () -> NpcJobGameTests::guardNeverTargetsPlayersOrNpcs);
        FUNCTIONS.register("guard_old_flags_become_entries", () -> NpcJobGameTests::guardOldFlagsBecomeEntries);
        FUNCTIONS.register("guard_keys_round_trip", () -> NpcJobGameTests::guardKeysRoundTrip);
        FUNCTIONS.register("healer_gives_regeneration_to_friend", () -> NpcJobGameTests::healerGivesRegenerationToFriend);
        FUNCTIONS.register("healer_type_decides_side", () -> NpcJobGameTests::healerTypeDecidesSide);
        FUNCTIONS.register("healer_not_on_itself_unless_set", () -> NpcJobGameTests::healerNotOnItselfUnlessSet);
        FUNCTIONS.register("healer_skips_mobs_when_massive_and_not_possible",
                () -> NpcJobGameTests::healerSkipsMobsWhenMassiveAndNotPossible);
        FUNCTIONS.register("healer_keys_round_trip", () -> NpcJobGameTests::healerKeysRoundTrip);
    }

    private NpcJobGameTests() {}

    // ---- helpers ----

    static CompoundTag snbt(String text) {
        try {
            return TagParser.parseCompoundFully(text);
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    /** Vanilla {@code /data merge entity}: the saved data merged with {@code patch}, loaded back, the UUID kept. */
    static void merge(GameTestHelper h, EntityCustomNpc npc, String patch) {
        CompoundTag data = NpcGameTests.saveNpc(h, npc);
        data.merge(snbt(patch));
        UUID uuid = npc.getUUID();
        npc.load(NpcGameTests.input(h, data));
        npc.setUUID(uuid);
    }

    static boolean hasJobGoal(EntityCustomNpc npc) {
        for (WrappedGoal goal : npc.goalSelector.getAvailableGoals()) {
            if (goal.getGoal() instanceof NpcJobGoal) {
                return true;
            }
        }
        return false;
    }

    private static void assertKept(GameTestHelper h, CompoundTag expected, CompoundTag saved) {
        for (String key : expected.keySet()) {
            h.assertValueEqual(expected.get(key), saved.get(key), "kept key " + key);
        }
    }

    // ---- framework ----

    private static void jobNoneByDefault(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        h.runAfterDelay(3, () -> {
            h.assertValueEqual(JobType.NONE, npc.job().type(), "job");
            h.assertValueEqual(0, NpcGameTests.saveNpc(h, npc).getIntOr("NpcJob", -1), "saved NpcJob");
            h.assertFalse(hasJobGoal(npc), "no job goal without a job");
            h.succeed();
        });
    }

    private static void jobGoalNeedsAiEnabled(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        var disabled = NpcCombatGameTests.npc(h, 3, 0);
        merge(h, npc, "{NpcJob:1}");
        merge(h, disabled, "{NpcJob:1, AIDisabled:1b}");
        h.runAfterDelay(3, () -> {
            h.assertValueEqual(JobType.BARD, npc.job().type(), "bard");
            h.assertTrue(hasJobGoal(npc), "a job adds the job goal");
            h.assertValueEqual(JobType.BARD, disabled.job().type(), "AIDisabled bard keeps its job");
            h.assertFalse(hasJobGoal(disabled), "AIDisabled: no job goal (1.12.2)");
            h.succeed();
        });
    }

    private static void bardKeysRoundTrip(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        String patch = "{NpcJob:1, BardSong:\"customnpcs:songs.a\", BardStreamer:0b, BardRangeData:[I;2,64,2,2,2,64,64,64]}";
        merge(h, npc, patch);
        h.assertValueEqual(JobType.BARD, npc.job().type(), "bard");
        CompoundTag saved = NpcGameTests.saveNpc(h, npc);
        assertKept(h, snbt(patch), saved);
        h.assertFalse(saved.contains("Type"), "the 1.12.2 Type key is not written");
        // A second load of the saved data gives the same data.
        var copy = NpcGameTests.loadNpc(h, saved);
        assertKept(h, snbt(patch), NpcGameTests.saveNpc(h, copy));
        h.succeed();
    }

    private static void puppetAndBuilderKeysKept(GameTestHelper h) {
        var puppet = NpcCombatGameTests.npc(h, 0, 0);
        String puppetPatch = "{NpcJob:9, PuppetHead:{RotationX:0.5f, RotationY:0.0f, RotationZ:-0.25f, Disabled:0b},"
                + " PuppetLArm2:{RotationX:1.0f, Disabled:1b}, PuppetAnimate:1b, PuppetAnimationSpeed:6,"
                + " Puppet:{PuppetHead:{RotationX:0.75f}, PuppetStanding:1b}}";
        merge(h, puppet, puppetPatch);
        h.assertValueEqual(JobType.PUPPET, puppet.job().type(), "puppet");
        assertKept(h, snbt(puppetPatch), NpcGameTests.saveNpc(h, puppet));

        var builder = NpcCombatGameTests.npc(h, 3, 0);
        String builderPatch = "{NpcJob:10, BuildX:5, BuildY:64, BuildZ:-3,"
                + " Placing:[{Pos:[I;1,2,3], Block:\"minecraft:stone\"}, {Pos:[I;1,3,3]}]}";
        merge(h, builder, builderPatch);
        h.assertValueEqual(JobType.BUILDER, builder.job().type(), "builder");
        CompoundTag saved = NpcGameTests.saveNpc(h, builder);
        assertKept(h, snbt(builderPatch), saved);
        h.assertFalse(saved.contains("PuppetHead"), "a builder keeps no puppet keys");
        h.succeed();
    }

    /** Ruling P1: until its own task, each job keeps its 1.12.2 keys as they were read (guard and healer are ported). */
    private static void unportedJobKeysKept(GameTestHelper h) {
        String[] patches = {
                "{NpcJob:5, FollowingEntityName:\"GtLeader\"}",
                "{NpcJob:7, ConversationDelay:400, ConversationRange:20, ConversationLines:[{Slot:0, Line:\"hi\", Npc:\"a\", Sound:\"\", Delay:40}]}",
                "{NpcJob:11, JobChestMode:2, Range:20}",
        };
        for (int i = 0; i < patches.length; i++) {
            var npc = NpcCombatGameTests.npc(h, 3 * i - 6, 4);
            merge(h, npc, patches[i]);
            assertKept(h, snbt(patches[i]), NpcGameTests.saveNpc(h, npc));
        }
        h.succeed();
    }

    private static void jobChangeResetsAndDropsOldKeys(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        merge(h, npc, "{NpcJob:1, BardSong:\"customnpcs:songs.a\"}");
        JobInterface bard = npc.job();
        h.assertValueEqual(JobType.BARD, bard.type(), "bard");
        merge(h, npc, "{NpcJob:1, BardStreamer:1b}");
        h.assertTrue(bard == npc.job(), "the same job id keeps the job");
        merge(h, npc, "{NpcJob:0}");
        h.assertValueEqual(JobType.NONE, npc.job().type(), "job replaced");
        CompoundTag saved = NpcGameTests.saveNpc(h, npc);
        h.assertFalse(saved.contains("BardSong"), "the old job's keys are dropped: " + saved.keySet());
        h.assertFalse(saved.contains("BardStreamer"), "BardStreamer dropped");
        h.succeed();
    }

    /** A job recording its hooks. */
    private static final class RecordingJob extends JobInterface {
        int resets;
        int starts;
        int updates;
        int killed;
        int deaths;
        int deletes;
        @Nullable
        Entity killer;

        RecordingJob(EntityCustomNpc npc) {
            super(npc);
        }

        @Override
        public JobType type() {
            return JobType.GUARD;
        }

        @Override
        public void load(ValueInput in) {}

        @Override
        public void save(ValueOutput out) {}

        @Override
        public boolean aiShouldExecute() {
            return true;
        }

        @Override
        public void aiStartExecuting() {
            starts++;
        }

        @Override
        public void aiUpdateTask() {
            updates++;
        }

        @Override
        public void reset() {
            resets++;
        }

        @Override
        public void killed() {
            killed++;
        }

        @Override
        public void aiDeathExecute(@Nullable Entity attacker) {
            deaths++;
            killer = attacker;
        }

        @Override
        public void delete() {
            deletes++;
        }
    }

    private static void jobHooksFollowNpcLife(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        npc.stats.setRespawnTime(1000);
        var job = new RecordingJob(npc);
        npc.setJob(job);
        h.assertValueEqual(1, job.resets, "a new job is reset on the server");
        var pig = h.spawn(EntityType.PIG, CENTER.east(3));
        h.runAfterDelay(5, () -> {
            h.assertTrue(hasJobGoal(npc), "job goal added");
            h.assertTrue(job.starts > 0 && job.updates > 0, "goal runs the job: " + job.starts + "/" + job.updates);
            npc.reset();
            h.assertValueEqual(2, job.resets, "NPC reset resets the job");
            npc.hurtServer(h.getLevel(), h.getLevel().damageSources().mobAttack(pig), 1000.0f);
            h.assertValueEqual(1, job.deaths, "death hook");
            h.assertTrue(job.killer == pig, "death hook gets the killer");
            h.succeedWhen(() -> {
                h.assertTrue(npc.isKilled(), "killed state");
                h.assertValueEqual(1, job.killed, "killed hook");
                if (!npc.isRemoved()) {
                    npc.discard();
                }
                h.assertValueEqual(1, job.deletes, "removal deletes the job");
                pig.discard();
            });
        });
    }

    // ---- lines ----

    private static void npcSaysLineToPlayer(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        npc.display.setName("GtLineA");
        for (int z = -3; z <= 3; z++) {
            for (int y = 0; y <= 3; y++) {
                h.setBlock(CENTER.offset(-2, y, z), Blocks.STONE);
            }
        }
        List<String> seen = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        ServerPlayer steve = NpcCommandGameTests.survivalServerPlayer(h, "Steve", c -> seen.add(c.getString()));
        ServerPlayer behind = NpcCommandGameTests.survivalServerPlayer(h, "GtLineHidden", c -> hidden.add(c.getString()));
        try {
            steve.snapTo(h.absoluteVec(NpcCombatGameTests.offset(3, 0)));
            behind.snapTo(h.absoluteVec(NpcCombatGameTests.offset(-4, 0)));
            NpcLines.say(npc, steve, "hi {player}", "");
            NpcLines.say(npc, steve, " \t ", "");
            NpcLines.say(npc, behind, "hi {player}", "");
            h.assertTrue(seen.contains("GtLineA: hi Steve"), "line in sight: " + seen);
            h.assertValueEqual(1L, seen.stream().filter(m -> m.startsWith("GtLineA:")).count(), "a blank line sends nothing: " + seen);
            h.assertFalse(hidden.stream().anyMatch(m -> m.startsWith("GtLineA:")), "nothing behind a wall: " + hidden);
        } finally {
            NpcStoryGameTests.removePlayer(h, steve);
            NpcStoryGameTests.removePlayer(h, behind);
        }
        h.succeed();
    }

    // ---- legacy data ----

    static String fixture(String name) {
        try (InputStream in = NpcJobGameTests.class.getResourceAsStream(FIXTURE + name)) {
            if (in == null) {
                throw new IllegalStateException("missing " + FIXTURE + name);
            }
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("unreadable " + FIXTURE + name, e);
        }
    }

    private static void legacyCloneJobItemsUpgraded(GameTestHelper h) {
        Vec3 source = NpcCombatGameTests.offset(0, 0);
        List<EntityCustomNpc> spawned = List.of();
        var store = CloneStore.of(h.getLevel().getServer());
        try {
            var dir = h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("customnpcs/clones/9");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.writeString(dir.resolve("GtJobGiver.json"), fixture("legacy_item_giver.json"));
            var run = NpcCommandGameTests.run(h, source, "noppes clone spawn GtJobGiver 9");
            h.assertValueEqual(1, run.result(), "spawn: " + run.error());
            spawned = h.getLevel().getEntitiesOfClass(EntityCustomNpc.class, AABB.ofSize(h.absoluteVec(source), 16, 16, 16),
                    npc -> npc.display.getName().equals("GtJobLegacyGiver"));
            h.assertValueEqual(1, spawned.size(), "legacy item giver spawned");
            var npc = spawned.get(0);
            h.assertValueEqual(JobType.ITEM_GIVER, npc.job().type(), "job kept");
            CompoundTag saved = NpcGameTests.saveNpc(h, npc);
            h.assertValueEqual(4, saved.getIntOr("NpcJob", -1), "NpcJob");
            h.assertFalse(saved.contains("Type"), "the 1.12.2 Type key is neither read nor written");
            h.assertValueEqual(1, saved.getIntOr("igCooldownType", -1), "item giver key kept");
            var items = saved.getCompoundOrEmpty("igJobInventory").getListOrEmpty("NpcMiscInv");
            h.assertValueEqual(1, items.size(), "one stack: " + items);
            var item = items.getCompoundOrEmpty(0);
            h.assertValueEqual("minecraft:poppy", item.getStringOr("id", ""), "1.12.2 red_flower:0 upgraded: " + item);
            h.assertValueEqual(0, item.getIntOr("Slot", -1), "slot kept");
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            store.delete(9, "GtJobGiver");
            spawned.forEach(EntityCustomNpc::discard);
        }
        h.succeed();
    }

    private static void legacyJobHoldingAndSpawnerEntriesUpgraded(GameTestHelper h) {
        CompoundTag legacy = snbt("{NpcJob:11, JobHolding:{id:\"minecraft:red_flower\", Count:3b, Damage:0s},"
                + " SettingWhenAlive:{SpawnType:0, DataEntitys:[{id:\"Zombie\", Health:20.0f}, {tab:1, name:\"GtHelper\"}]},"
                + " DataEntitysWhenDead:[{id:\"Skeleton\"}], SpawnerNBT1:{id:\"Pig\"},"
                + " SettingWhenDead:{DataEntitys:[{id:\"minecraft:cow\", DataVersion:4000}]}}");
        var result = LegacyCloneUpgrader.upgrade(legacy, h.getLevel().registryAccess());
        CompoundTag tag = result.tag();
        CompoundTag holding = tag.getCompoundOrEmpty("JobHolding");
        h.assertValueEqual("minecraft:poppy", holding.getStringOr("id", ""), "JobHolding upgraded: " + holding);
        h.assertValueEqual(3, holding.getIntOr("count", 0), "JobHolding count");
        var alive = tag.getCompoundOrEmpty("SettingWhenAlive").getListOrEmpty("DataEntitys");
        h.assertValueEqual(1343, alive.getCompoundOrEmpty(0).getIntOr("DataVersion", 0), "entity entry marked 1.12.2");
        h.assertValueEqual("Zombie", alive.getCompoundOrEmpty(0).getStringOr("id", ""), "entity entry left for the spawn");
        h.assertFalse(alive.getCompoundOrEmpty(1).contains("DataVersion"), "a clone entry is not an entity");
        h.assertValueEqual(1343, tag.getListOrEmpty("DataEntitysWhenDead").getCompoundOrEmpty(0).getIntOr("DataVersion", 0),
                "old-form entry marked");
        h.assertValueEqual(1343, tag.getCompoundOrEmpty("SpawnerNBT1").getIntOr("DataVersion", 0), "oldest-form entry marked");
        h.assertValueEqual(4000, tag.getCompoundOrEmpty("SettingWhenDead").getListOrEmpty("DataEntitys").getCompoundOrEmpty(0)
                .getIntOr("DataVersion", 0), "a marked entry keeps its version");
        h.assertFalse(legacy.getCompoundOrEmpty("SpawnerNBT1").contains("DataVersion"), "the legacy tag is not changed");

        CompoundTag air = LegacyCloneUpgrader.upgrade(snbt("{NpcJob:11, JobHolding:{id:\"minecraft:air\", Count:0b, Damage:0s}}"),
                h.getLevel().registryAccess()).tag();
        h.assertFalse(air.contains("JobHolding"), "an empty 1.12.2 stack is removed");
        h.succeed();
    }

    // ---- guard ----

    /** A zombie that does not move, fight or burn in the sun (a helmet), so only the NPC can kill it. */
    private static <T extends LivingEntity> T still(T entity) {
        if (entity instanceof net.minecraft.world.entity.Mob mob) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
        }
        entity.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.STONE_BUTTON));
        return entity;
    }

    private static EntityCustomNpc guard(GameTestHelper h, double dx, double dz, String targets) {
        var npc = NpcCombatGameTests.npc(h, dx, dz);
        merge(h, npc, "{NpcJob:3, " + targets + "}");
        h.assertValueEqual(JobType.GUARD, npc.job().type(), "guard job");
        return npc;
    }

    private static void legacyEntityNamesAllResolve(GameTestHelper h) {
        for (String name : LegacyEntityNames.names()) {
            var id = LegacyEntityNames.idFor(name).orElseThrow();
            h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(id),
                    "1.12.2 name " + name + " -> " + id + " is not an entity type");
        }
        h.succeed();
    }

    private static void guardAttacksListedZombie(GameTestHelper h) {
        var npc = guard(h, 0, 0, "GuardTargets:[{Line:\"entity.Zombie.name\"}]");
        var zombie = still(h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(5, 0)));
        h.succeedWhen(() -> {
            h.assertFalse(zombie.isAlive(), "the guard kills the listed zombie");
            h.assertTrue(zombie.getLastHurtByMob() == npc || zombie.getKillCredit() == npc,
                    "killed by the guard: " + zombie.getLastHurtByMob());
        });
    }

    private static void guardAcceptsEntityIds(GameTestHelper h) {
        var npc = guard(h, 0, 0, "GuardTargets:[{Line:\"minecraft:husk\"}]");
        var husk = still(h.spawn(EntityType.HUSK, NpcCombatGameTests.offset(5, 0)));
        h.succeedWhen(() -> {
            h.assertFalse(husk.isAlive(), "the guard kills the husk listed by id");
        });
    }

    private static void guardIgnoresUnlisted(GameTestHelper h) {
        var npc = guard(h, 0, 0, "GuardTargets:[{Line:\"entity.Zombie.name\"}]");
        var skeleton = still(h.spawn(EntityType.SKELETON, NpcCombatGameTests.offset(5, 0)));
        h.runAfterDelay(60, () -> {
            h.assertTrue(npc.getTarget() != skeleton, "an unlisted skeleton is not targeted");
            h.assertTrue(skeleton.isAlive() && skeleton.getHealth() >= skeleton.getMaxHealth(), "skeleton untouched");
            skeleton.discard();
            h.succeed();
        });
    }

    private static void guardNeverTargetsPlayersOrNpcs(GameTestHelper h) {
        var npc = guard(h, 0, 0, "GuardTargets:[{Line:\"entity.Player.name\"}, {Line:\"minecraft:player\"},"
                + " {Line:\"GtGuardOther\"}, {Line:\"customnpcs:customnpc\"}]");
        var other = NpcCombatGameTests.npc(h, 4, 0);
        other.display.setName("GtGuardOther");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtGuardPlayer");
        try {
            player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(3, 3)));
            JobGuard job = (JobGuard) npc.job();
            h.assertFalse(job.matches(player), "players never match");
            h.assertFalse(job.matches(other), "NPCs never match");
            h.runAfterDelay(60, () -> {
                try {
                    h.assertTrue(npc.getTarget() == null, "no target: " + npc.getTarget());
                    h.assertTrue(player.getHealth() >= player.getMaxHealth(), "player untouched");
                } finally {
                    NpcStoryGameTests.removePlayer(h, player);
                }
                h.succeed();
            });
        } catch (RuntimeException | Error e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void guardOldFlagsBecomeEntries(GameTestHelper h) {
        var mobs = guard(h, -4, 0, "GuardAttackMobs:1b");
        var creepers = guard(h, 0, 0, "GuardAttackCreepers:1b");
        var animals = guard(h, 4, 0, "GuardAttackAnimals:1b");
        List<String> mobList = ((JobGuard) mobs.job()).targets();
        List<String> creeperList = ((JobGuard) creepers.job()).targets();
        List<String> animalList = ((JobGuard) animals.job()).targets();
        h.assertTrue(mobList.contains("minecraft:zombie"), "mobs: zombie listed: " + mobList);
        h.assertFalse(mobList.contains("minecraft:creeper"), "mobs flag leaves the creeper out");
        h.assertTrue(creeperList.contains("minecraft:creeper"), "creepers flag lists the creeper: " + creeperList);
        h.assertFalse(creeperList.contains("minecraft:zombie"), "creepers flag does not list the zombie");
        h.assertTrue(animalList.contains("minecraft:cow") && animalList.contains("minecraft:pig"), "animals listed: " + animalList);
        h.assertFalse(animalList.contains("minecraft:zombie"), "animals flag does not list the zombie");
        h.assertFalse(mobList.contains("customnpcs:customnpc"), "the NPC type is never listed");
        CompoundTag saved = NpcGameTests.saveNpc(h, mobs);
        h.assertFalse(saved.contains("GuardAttackMobs"), "the old flag is not written back: " + saved.keySet());
        h.assertTrue(saved.getListOrEmpty("GuardTargets").size() == mobList.size(), "entries are written as GuardTargets");
        h.succeed();
    }

    private static void guardKeysRoundTrip(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        // The 1.12.2 form: a list of {Line} compounds (NBTTags.nbtStringList); plain strings are read too.
        merge(h, npc, "{NpcJob:3, GuardTargets:[{Line:\"entity.Zombie.name\"}, {Line:\"minecraft:skeleton\"}, {Line:\"entity.NoSuch.name\"}]}");
        h.assertValueEqual(List.of("entity.Zombie.name", "minecraft:skeleton", "entity.NoSuch.name"),
                ((JobGuard) npc.job()).targets(), "targets as written");
        CompoundTag saved = NpcGameTests.saveNpc(h, npc);
        h.assertValueEqual(snbt("{GuardTargets:[{Line:\"entity.Zombie.name\"}, {Line:\"minecraft:skeleton\"}, {Line:\"entity.NoSuch.name\"}]}")
                .get("GuardTargets"), saved.get("GuardTargets"), "saved GuardTargets");
        var plain = NpcCombatGameTests.npc(h, 3, 0);
        merge(h, plain, "{NpcJob:3, GuardTargets:[\"entity.Zombie.name\"]}");
        h.assertValueEqual(List.of("entity.Zombie.name"), ((JobGuard) plain.job()).targets(), "plain strings are read");
        h.succeed();
    }

    // ---- healer ----

    private static String heal(int potion, int distance, int speed, int type, boolean massive, boolean mobs, boolean self) {
        return "{PotionID:" + potion + ", Distance:" + distance + ", Speed:" + speed + ", Time:600, Amplifier:0, Type:" + type
                + "b, OnHimself:" + (self ? 1 : 0) + "b, PossibleOnMobs:" + (mobs ? 1 : 0) + "b, IsMassive:" + (massive ? 1 : 0) + "b}";
    }

    private static EntityCustomNpc healer(GameTestHelper h, double dx, double dz, String... effects) {
        var npc = NpcCombatGameTests.npc(h, dx, dz);
        merge(h, npc, "{NpcJob:2, HealerData:[" + String.join(", ", effects) + "]}");
        h.assertValueEqual(JobType.HEALER, npc.job().type(), "healer job");
        return npc;
    }

    private static void healerKeysRoundTrip(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        String effect = heal(19, 12, 40, 1, true, false, true);
        merge(h, npc, "{NpcJob:2, HealerData:[" + effect + ", {PotionID:99, Distance:1, Speed:5}]}");
        var list = NpcGameTests.saveNpc(h, npc).getListOrEmpty("HealerData");
        h.assertValueEqual(2, list.size(), "an unknown potion id is skipped at work but kept: " + list);
        h.assertValueEqual(snbt(effect), list.getCompoundOrEmpty(0), "effect saved as read");
        h.assertValueEqual(99, list.getCompoundOrEmpty(1).getIntOr("PotionID", 0), "unknown id kept");
        // the old form is read and written as HealerData
        var old = NpcCombatGameTests.npc(h, 3, 0);
        merge(h, old, "{NpcJob:2, HealerRange:6, HealerSpeed:4, HealerType:1b, BeaconEffects:[{Slot:10, Integer:1}]}");
        CompoundTag saved = NpcGameTests.saveNpc(h, old);
        h.assertFalse(saved.contains("HealerRange"), "old keys are not written back");
        var first = saved.getListOrEmpty("HealerData").getCompoundOrEmpty(0);
        h.assertValueEqual(10, first.getIntOr("PotionID", 0), "old form: regeneration");
        h.assertValueEqual(10, first.getIntOr("Speed", 0), "old form: speed floor");
        h.assertValueEqual(1, first.getIntOr("Amplifier", 0), "old form: amplifier");
        h.succeed();
    }

    private static void healerGivesRegenerationToFriend(GameTestHelper h) {
        var npc = healer(h, 0, 0, heal(10, 6, 20, 0, false, true, false));
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtHealFriend");
        try {
            player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(3, 0)));
            h.assertFalse(npc.getFaction() == null, "faction");
            h.succeedWhen(() -> {
                try {
                    h.assertTrue(player.hasEffect(MobEffects.REGENERATION), "the friendly player is healed");
                } finally {
                    if (player.hasEffect(MobEffects.REGENERATION)) {
                        NpcStoryGameTests.removePlayer(h, player);
                    }
                }
            });
        } catch (RuntimeException | Error e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void healerTypeDecidesSide(GameTestHelper h) {
        // Three healers, one potion each: regeneration for type 0, speed for 1, jump boost for 2.
        healer(h, -4, 0, heal(10, 12, 20, 0, true, true, false));
        healer(h, -4, 2, heal(1, 12, 20, 1, true, true, false));
        healer(h, -4, -2, heal(8, 12, 20, 2, true, true, false));
        var zombie = still(h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0)));
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtHealSides");
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(2, 2)));
        h.succeedWhen(() -> {
            h.assertTrue(player.hasEffect(MobEffects.REGENERATION), "type 0 heals the friend");
            h.assertTrue(zombie.hasEffect(MobEffects.SPEED), "type 1 heals the enemy");
            h.assertTrue(player.hasEffect(MobEffects.JUMP_BOOST) && zombie.hasEffect(MobEffects.JUMP_BOOST), "type 2 heals both");
            h.assertFalse(zombie.hasEffect(MobEffects.REGENERATION), "type 0 leaves the zombie");
            h.assertFalse(player.hasEffect(MobEffects.SPEED), "type 1 leaves the friend");
            NpcStoryGameTests.removePlayer(h, player);
            zombie.discard();
        });
    }

    private static void healerNotOnItselfUnlessSet(GameTestHelper h) {
        var plain = healer(h, -2, 0, heal(10, 8, 20, 2, true, true, false));
        var selfish = healer(h, 2, 0, heal(11, 8, 20, 2, true, true, true));
        h.succeedWhen(() -> {
            h.assertTrue(selfish.hasEffect(MobEffects.REGENERATION), "the other healer reaches its neighbour");
            h.assertTrue(selfish.hasEffect(MobEffects.RESISTANCE), "OnHimself heals itself");
            h.assertFalse(plain.hasEffect(MobEffects.REGENERATION), "no OnHimself: not itself");
        });
    }

    private static void healerSkipsMobsWhenMassiveAndNotPossible(GameTestHelper h) {
        healer(h, -4, 0, heal(10, 12, 20, 2, true, false, false), heal(1, 12, 20, 2, true, false, false));
        healer(h, -4, 3, heal(11, 12, 20, 2, true, true, false));
        var zombie = still(h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(2, 0)));
        var pig = still(h.spawn(EntityType.PIG, NpcCombatGameTests.offset(2, 2)));
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtHealMobs");
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(2, -2)));
        h.succeedWhen(() -> {
            h.assertTrue(player.hasEffect(MobEffects.REGENERATION), "the player is healed");
            h.assertTrue(zombie.hasEffect(MobEffects.RESISTANCE) && pig.hasEffect(MobEffects.RESISTANCE),
                    "PossibleOnMobs heals the mobs");
            h.assertFalse(zombie.hasEffect(MobEffects.REGENERATION) || pig.hasEffect(MobEffects.REGENERATION),
                    "massive without PossibleOnMobs skips monsters and animals");
            h.assertFalse(zombie.hasEffect(MobEffects.SPEED) || pig.hasEffect(MobEffects.SPEED), "also for a second effect");
            NpcStoryGameTests.removePlayer(h, player);
            zombie.discard();
            pig.discard();
        });
    }
}
