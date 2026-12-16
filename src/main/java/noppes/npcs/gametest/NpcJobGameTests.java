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
import net.minecraft.world.entity.ai.goal.WrappedGoal;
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
import noppes.npcs.roles.JobInterface;
import noppes.npcs.roles.JobType;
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

    /** Ruling P1: until its own task, each job keeps its 1.12.2 keys as they were read. */
    private static void unportedJobKeysKept(GameTestHelper h) {
        String[] patches = {
                "{NpcJob:3, GuardTargets:[\"entity.Zombie.name\", \"minecraft:skeleton\"]}",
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
}
