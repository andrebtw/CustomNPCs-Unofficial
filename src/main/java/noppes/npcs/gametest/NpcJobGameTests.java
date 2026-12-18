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
import net.minecraft.nbt.ByteTag;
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
import noppes.npcs.clone.CloneText;
import noppes.npcs.clone.LegacyCloneUpgrader;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.roles.JobFollower;
import noppes.npcs.roles.JobGuard;
import noppes.npcs.roles.JobHealer;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.roles.JobChunkLoader;
import noppes.npcs.roles.JobConversation;
import noppes.npcs.roles.JobInterface;
import noppes.npcs.roles.JobItemGiver;
import noppes.npcs.roles.data.PlayerItemGiverData;
import noppes.npcs.roles.JobType;
import noppes.npcs.constants.EnumQuestCompletion;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.util.CostItems;
import noppes.npcs.world.NpcChunkTickets;
import noppes.npcs.util.LegacyEntityNames;
import noppes.npcs.util.LegacyWorldImport;
import noppes.npcs.world.GlobalData;
import noppes.npcs.util.NpcLines;

/** Stage 2d-6: the job framework, NPC lines and the jobs' kept 1.12.2 data. Run in the 33x33 arena. */
public final class NpcJobGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** Tests that replace the server's {@code customnpcs_global}: run in {@link GlobalDataEnvironment}, one batch alone. */
    static final DeferredRegister<Consumer<GameTestHelper>> GLOBAL =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /**
     * Tests that wait on wall-clock millis: the GameTest server ticks as fast as it can (thousands of ticks a second
     * when little else runs), so the arena with {@link #WALL_CLOCK_TICKS}; they succeed as soon as the time has passed.
     */
    static final DeferredRegister<Consumer<GameTestHelper>> WALL_CLOCK =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final int WALL_CLOCK_TICKS = 100_000;

    /** Tests that need peaceful difficulty: run in {@link PeacefulEnvironment}, one batch alone. */
    static final DeferredRegister<Consumer<GameTestHelper>> PEACEFUL =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static final String FIXTURE = "/data/customnpcs/gametest_fixture/jobs/";

    static {
        FUNCTIONS.register("chunk_loader_forces_3x3_after_player_seen", () -> NpcJobGameTests::chunkLoaderForces3x3AfterPlayerSeen);
        FUNCTIONS.register("chunk_loader_releases_after_timeout", () -> NpcJobGameTests::chunkLoaderReleasesAfterTimeout);
        FUNCTIONS.register("chunk_loader_follows_npc", () -> NpcJobGameTests::chunkLoaderFollowsNpc);
        FUNCTIONS.register("chunk_loader_releases_on_removal", () -> NpcJobGameTests::chunkLoaderReleasesOnRemoval);
        FUNCTIONS.register("stale_ticket_released_after_start", () -> NpcJobGameTests::staleTicketReleasedAfterStart);
        FUNCTIONS.register("inherited_ticket_survives_server_start", () -> NpcJobGameTests::inheritedTicketSurvivesServerStart);
        FUNCTIONS.register("future_last_seen_reads_as_now", () -> NpcJobGameTests::futureLastSeenReadsAsNow);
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
        FUNCTIONS.register("follower_walks_to_named_leader", () -> NpcJobGameTests::followerWalksToNamedLeader);
        FUNCTIONS.register("follower_ignores_other_names", () -> NpcJobGameTests::followerIgnoresOtherNames);
        FUNCTIONS.register("follower_stops_when_leader_killed", () -> NpcJobGameTests::followerStopsWhenLeaderKilled);
        FUNCTIONS.register("follower_teleports_when_no_path", () -> NpcJobGameTests::followerTeleportsWhenNoPath);
        FUNCTIONS.register("follower_does_not_walk_home_while_following",
                () -> NpcJobGameTests::followerDoesNotWalkHomeWhileFollowing);
        FUNCTIONS.register("follower_keys_round_trip", () -> NpcJobGameTests::followerKeysRoundTrip);
        FUNCTIONS.register("conversation_lines_in_order", () -> NpcJobGameTests::conversationLinesInOrder);
        FUNCTIONS.register("conversation_waits_for_all_speakers", () -> NpcJobGameTests::conversationWaitsForAllSpeakers);
        FUNCTIONS.register("conversation_mode_waits_for_player", () -> NpcJobGameTests::conversationModeWaitsForPlayer);
        FUNCTIONS.register("conversation_availability_filters_listeners",
                () -> NpcJobGameTests::conversationAvailabilityFiltersListeners);
        FUNCTIONS.register("conversation_starts_quest_at_end", () -> NpcJobGameTests::conversationStartsQuestAtEnd);
        FUNCTIONS.register("conversation_stops_when_speaker_fights",
                () -> NpcJobGameTests::conversationStopsWhenSpeakerFights);
        FUNCTIONS.register("conversation_old_mode_int_loads", () -> NpcJobGameTests::conversationOldModeIntLoads);
        FUNCTIONS.register("item_giver_gives_all", () -> NpcJobGameTests::itemGiverGivesAll);
        FUNCTIONS.register("item_giver_random_gives_one", () -> NpcJobGameTests::itemGiverRandomGivesOne);
        FUNCTIONS.register("item_giver_remaining_skips_owned", () -> NpcJobGameTests::itemGiverRemainingSkipsOwned);
        FUNCTIONS.register("item_giver_not_owned_any_refuses_owner",
                () -> NpcJobGameTests::itemGiverNotOwnedAnyRefusesOwner);
        FUNCTIONS.register("item_giver_chained_starts_at_first_slot",
                () -> NpcJobGameTests::itemGiverChainedStartsAtFirstSlot);
        FUNCTIONS.register("item_giver_gives_once_while_standing", () -> NpcJobGameTests::itemGiverGivesOnceWhileStanding);
        FUNCTIONS.register("item_giver_once_and_daily", () -> NpcJobGameTests::itemGiverOnceAndDaily);
        FUNCTIONS.register("item_giver_full_inventory_keeps_cooldown",
                () -> NpcJobGameTests::itemGiverFullInventoryKeepsCooldown);
        FUNCTIONS.register("item_giver_availability_and_sight", () -> NpcJobGameTests::itemGiverAvailabilityAndSight);
        FUNCTIONS.register("item_giver_record_survives_relogin", () -> NpcJobGameTests::itemGiverRecordSurvivesRelogin);
        FUNCTIONS.register("item_giver_keys_round_trip", () -> NpcJobGameTests::itemGiverKeysRoundTrip);
        FUNCTIONS.register("global_dat_raises_counter", () -> NpcJobGameTests::globalDatRaisesCounter);
        FUNCTIONS.register("legacy_item_giver_clone_gives_upgraded_item",
                () -> NpcJobGameTests::legacyItemGiverCloneGivesUpgradedItem);
        FUNCTIONS.register("farmer_harvests_ripe_wheat_into_chest", () -> NpcJobGameTests::farmerHarvestsRipeWheatIntoChest);
        FUNCTIONS.register("farmer_harvests_once", () -> NpcJobGameTests::farmerHarvestsOnce);
        FUNCTIONS.register("farmer_leaves_unripe", () -> NpcJobGameTests::farmerLeavesUnripe);
        FUNCTIONS.register("farmer_drop_and_discard_modes", () -> NpcJobGameTests::farmerDropAndDiscardModes);
        FUNCTIONS.register("farmer_takes_melon_beside_stem", () -> NpcJobGameTests::farmerTakesMelonBesideStem);
        FUNCTIONS.register("farmer_keeps_return_to_start", () -> NpcJobGameTests::farmerKeepsReturnToStart);
        FUNCTIONS.register("farmer_wanderer_still_reaches_crop_and_chest",
                () -> NpcJobGameTests::farmerWandererStillReachesCropAndChest);
        FUNCTIONS.register("farmer_without_chest_drops", () -> NpcJobGameTests::farmerWithoutChestDrops);
        FUNCTIONS.register("farmer_fights_back_while_harvesting", () -> NpcJobGameTests::farmerFightsBackWhileHarvesting);
        FUNCTIONS.register("farmer_range_round_trips", () -> NpcJobGameTests::farmerRangeRoundTrips);
        FUNCTIONS.register("spawner_spawns_helper_when_attacked", () -> NpcJobGameTests::spawnerSpawnsHelperWhenAttacked);
        FUNCTIONS.register("spawner_waits_for_target_in_aggro_range",
                () -> NpcJobGameTests::spawnerWaitsForTargetInAggroRange);
        FUNCTIONS.register("spawner_one_by_one_cycles", () -> NpcJobGameTests::spawnerOneByOneCycles);
        FUNCTIONS.register("spawner_all_spawns_every_entry", () -> NpcJobGameTests::spawnerAllSpawnsEveryEntry);
        FUNCTIONS.register("spawner_dead_set_on_death", () -> NpcJobGameTests::spawnerDeadSetOnDeath);
        FUNCTIONS.register("spawner_despawns_helper_without_target", () -> NpcJobGameTests::spawnerDespawnsHelperWithoutTarget);
        FUNCTIONS.register("spawner_adopts_living_helpers_after_reload",
                () -> NpcJobGameTests::spawnerAdoptsLivingHelpersAfterReload);
        FUNCTIONS.register("spawner_adopts_helpers_that_load_late",
                () -> NpcJobGameTests::spawnerAdoptsHelpersThatLoadLate);
        FUNCTIONS.register("spawner_entity_entry_upgrades_legacy", () -> NpcJobGameTests::spawnerEntityEntryUpgradesLegacy);
        FUNCTIONS.register("exit_jobs_story", () -> NpcJobGameTests::exitJobsStory);
        GLOBAL.register("item_giver_id_assigned_on_first_tick", () -> NpcJobGameTests::itemGiverIdAssignedOnFirstTick);
        WALL_CLOCK.register("spawner_respects_cooldown", () -> NpcJobGameTests::spawnerRespectsCooldown);
        PEACEFUL.register("spawner_skips_monsters_in_peaceful", () -> NpcJobGameTests::spawnerSkipsMonstersInPeaceful);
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

    // ---- follower ----

    private static EntityCustomNpc follower(GameTestHelper h, double dx, double dz, String leaderName, int aggroRange) {
        var npc = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(), NpcCombatGameTests.offset(dx, dz));
        npc.stats.setAggroRange(aggroRange);
        merge(h, npc, "{NpcJob:5, FollowingEntityName:\"" + leaderName + "\"}");
        h.assertValueEqual(JobType.FOLLOWER, npc.job().type(), "follower job");
        return npc;
    }

    private static EntityCustomNpc leader(GameTestHelper h, double dx, double dz, String name) {
        var npc = NpcCombatGameTests.npc(h, dx, dz);
        npc.display.setName(name);
        return npc;
    }

    @Nullable
    private static EntityCustomNpc leaderOf(EntityCustomNpc follower) {
        return (EntityCustomNpc) ((JobFollower) follower.job()).leader();
    }

    private static void followerWalksToNamedLeader(GameTestHelper h) {
        var leader = leader(h, 6, 0, "GtLeadA");
        var npc = follower(h, -6, 0, "gtleada", 16);
        h.succeedWhen(() -> {
            h.assertTrue(leaderOf(npc) == leader, "the leader is found ignoring case: " + leaderOf(npc));
            h.assertTrue(npc.getOwner() == leader, "the leader is the owner");
            h.assertTrue(npc.isFollower(), "isFollower");
            h.assertTrue(npc.followRange() == 4, "follow range 4 with an owner");
            h.assertTrue(npc.distanceTo(leader) < 5.0f, "within 5 blocks: " + npc.distanceTo(leader));
        });
    }

    private static void followerIgnoresOtherNames(GameTestHelper h) {
        leader(h, 8, 0, "GtLeadC");
        var npc = follower(h, -4, 0, "GtLeadB", 16);
        Vec3 start = npc.position();
        h.runAfterDelay(80, () -> {
            h.assertTrue(leaderOf(npc) == null, "no leader: " + leaderOf(npc));
            h.assertTrue(npc.getOwner() == null, "no owner");
            h.assertTrue(horizontal(npc.position().subtract(start)) < 0.5d,
                    "the follower stands: " + npc.position().distanceTo(start));
            h.succeed();
        });
    }

    private static void followerStopsWhenLeaderKilled(GameTestHelper h) {
        var leader = leader(h, 3, 0, "GtLeadD");
        var npc = follower(h, 0, 0, "GtLeadD", 16);
        h.runAfterDelay(40, () -> {
            h.assertTrue(leaderOf(npc) == leader, "leader found");
            leader.kill(h.getLevel());
            h.assertTrue(leaderOf(npc) == null, "a killed leader is dropped");
            h.assertTrue(npc.getOwner() == null, "no owner");
            Vec3 still = npc.position();
            h.runAfterDelay(60, () -> {
                h.assertTrue(leaderOf(npc) == null, "still no leader");
                h.assertTrue(npc.position().distanceTo(still) < 0.2d, "the follower stands: " + npc.position().distanceTo(still));
                h.assertTrue(npc.getNavigation().isDone(), "no path");
                h.succeed();
            });
        });
    }

    private static void followerTeleportsWhenNoPath(GameTestHelper h) {
        // A 6 high stone column 14 blocks east, the leader on top: no path, and 22 blocks away.
        for (int y = 1; y <= 6; y++) {
            h.setBlock(new net.minecraft.core.BlockPos(CENTER.getX() + 14, y, CENTER.getZ()), Blocks.STONE);
        }
        var leader = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(),
                new Vec3(CENTER.getX() + 14.5, 7, CENTER.getZ() + 0.5));
        leader.display.setName("GtLeadE");
        var npc = follower(h, -8, 0, "GtLeadE", 30);
        h.succeedWhen(() -> {
            h.assertTrue(leaderOf(npc) == leader, "leader found");
            h.assertTrue(npc.distanceTo(leader) < 4.0f, "the follower ends next to the leader: " + npc.distanceTo(leader));
        });
    }

    private static void followerDoesNotWalkHomeWhileFollowing(GameTestHelper h) {
        var leader = leader(h, 2, 0, "GtLeadF");
        leader.ai.setReturnToStart(false); // or the leader walks home itself
        var npc = follower(h, 0, 0, "GtLeadF", 16);
        npc.ai.setReturnToStart(true);
        Vec3 home = npc.position();
        h.runAfterDelay(30, () -> {
            h.assertTrue(leaderOf(npc) == leader, "leader found");
            Vec3 away = h.absoluteVec(NpcCombatGameTests.offset(10, 0));
            leader.teleportTo(away.x, leader.getY(), away.z);
        });
        h.succeedWhen(() -> {
            h.assertTrue(npc.distanceTo(leader) < 5.0f, "stays near the leader: " + npc.distanceTo(leader));
            h.assertTrue(horizontal(npc.position().subtract(home)) > 3.0d, "not walked home: " + npc.position());
        });
    }

    private static double horizontal(Vec3 v) {
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }

    private static void followerKeysRoundTrip(GameTestHelper h) {
        var npc = follower(h, 0, 0, "GtLeadG", 16);
        CompoundTag saved = NpcGameTests.saveNpc(h, npc);
        h.assertValueEqual("GtLeadG", saved.getStringOr("FollowingEntityName", "?"), "name kept");
        h.assertValueEqual(5, saved.getIntOr("NpcJob", -1), "job id");
        h.succeed();
    }

    // ---- conversation ----

    private static String line(int slot, String text, String npc, int delay) {
        return "{Slot:" + slot + ", Line:\"" + text + "\", Npc:\"" + npc + "\", Sound:\"\", Delay:" + delay + "}";
    }

    private static EntityCustomNpc speaker(GameTestHelper h, String name, double dx, double dz) {
        var npc = NpcCombatGameTests.npc(h, dx, dz);
        npc.display.setName(name);
        return npc;
    }

    /** Turns {@code host} into a conversation with a 20 tick delay and {@code extra} keys. */
    private static void conversation(GameTestHelper h, EntityCustomNpc host, String lines, String extra) {
        merge(h, host, "{NpcJob:7, ConversationDelay:20, ConversationRange:20, ConversationLines:[" + lines + "]" + extra + "}");
        h.assertValueEqual(JobType.CONVERSATION, host.job().type(), "conversation job");
    }

    private static ServerPlayer listener(GameTestHelper h, String name, double dx, double dz, List<String> messages) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name, c -> {
            if (isConversationLine(c.getString())) {
                messages.add(c.getString());
            }
        });
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(dx, dz)));
        return player;
    }

    /** A chat line from a conversation test NPC; chat broadcasts of other tests reach every player too. */
    private static boolean isConversationLine(String message) {
        return message.matches("GtConv[A-J]: .*");
    }


    private static void conversationLinesInOrder(GameTestHelper h) {
        var a = speaker(h, "GtConvA", 0, 0);
        speaker(h, "GtConvB", 3, 0);
        conversation(h, a, line(0, "one", "GtConvA", 0) + "," + line(1, "two", "GtConvB", 10) + ","
                + line(2, "three", "GtConvA", 15), "");
        List<String> messages = new ArrayList<>();
        List<Long> times = new ArrayList<>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtConvP1", c -> {
            if (isConversationLine(c.getString())) {
                messages.add(c.getString());
                times.add(h.getLevel().getGameTime());
            }
        });
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(6, 0)));
        h.succeedWhen(() -> {
            h.assertTrue(messages.size() >= 3, "three lines said: " + messages);
            h.assertValueEqual(List.of("GtConvA: one", "GtConvB: two", "GtConvA: three"), messages.subList(0, 3), "order");
            h.assertTrue(times.get(1) - times.get(0) >= 8, "line two waits its delay: " + times);
            h.assertTrue(times.get(2) - times.get(1) >= 12, "line three waits its delay: " + times);
            NpcStoryGameTests.removePlayer(h, player);
        });
    }

    private static void conversationWaitsForAllSpeakers(GameTestHelper h) {
        var a = speaker(h, "GtConvC", 0, 0);
        conversation(h, a, line(0, "one", "GtConvC", 0) + "," + line(1, "two", "GtConvD", 10), "");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = listener(h, "GtConvP2", 4, 0, messages);
        h.runAfterDelay(80, () -> {
            h.assertTrue(messages.isEmpty(), "no line while a speaker is absent: " + messages);
            speaker(h, "GtConvD", 3, 0);
            h.succeedWhen(() -> {
                h.assertTrue(messages.contains("GtConvC: one") && messages.contains("GtConvD: two"),
                        "the conversation starts once everyone is there: " + messages);
                NpcStoryGameTests.removePlayer(h, player);
            });
        });
    }

    private static void conversationModeWaitsForPlayer(GameTestHelper h) {
        // A long conversation (five lines, 30 ticks apart) runs for 120+ ticks once started, so a sample of
        // isWorking() every tick shows it if the mode were ignored. The player stands outside the range.
        var a = speaker(h, "GtConvE", 0, 0);
        conversation(h, a, line(0, "hello", "GtConvE", 0) + "," + line(1, "l1", "GtConvE", 30) + ","
                + line(2, "l2", "GtConvE", 30) + "," + line(3, "l3", "GtConvE", 30) + "," + line(4, "l4", "GtConvE", 30),
                ", ConversationMode:1b");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = listener(h, "GtConvP3", 30, 0, messages);
        boolean[] startedEarly = {false};
        boolean[] waiting = {true};
        h.onEachTick(() -> {
            if (waiting[0] && ((JobConversation) a.job()).isWorking()) {
                startedEarly[0] = true;
            }
        });
        h.runAfterDelay(100, () -> {
            waiting[0] = false;
            h.assertFalse(startedEarly[0], "mode on: not started while no player is in range");
            h.assertTrue(messages.isEmpty(), "nothing said: " + messages);
            player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(4, 0)));
            h.succeedWhen(() -> {
                h.assertTrue(messages.contains("GtConvE: hello"), "starts when a player arrives: " + messages);
                NpcStoryGameTests.removePlayer(h, player);
            });
        });
    }

    private static void conversationAvailabilityFiltersListeners(GameTestHelper h) {
        var a = speaker(h, "GtConvF", 0, 0);
        conversation(h, a, line(0, "hello", "GtConvF", 0),
                ", ConversationAvailability:{AvailabilityPlayerNames:[{Name:\"GtConvP4\", Availability:0}]}");
        List<String> first = new ArrayList<>();
        List<String> second = new ArrayList<>();
        ServerPlayer p1 = listener(h, "GtConvP4", 4, 0, first);
        ServerPlayer p2 = listener(h, "GtConvP5", 4, 2, second);
        h.succeedWhen(() -> {
            h.assertTrue(first.contains("GtConvF: hello"), "the named player hears it: " + first);
            h.assertTrue(second.isEmpty(), "the other player does not: " + second);
            NpcStoryGameTests.removePlayer(h, p1);
            NpcStoryGameTests.removePlayer(h, p2);
        });
    }

    private static void conversationStartsQuestAtEnd(GameTestHelper h) {
        String category = "GtConvQuest";
        var a = speaker(h, "GtConvG", 0, 0);
        List<String> messages = new ArrayList<>();
        ServerPlayer fresh = listener(h, "GtConvP6", 4, 0, messages);
        ServerPlayer done = listener(h, "GtConvP7", 4, 2, new ArrayList<>());
        var quests = NpcStoryGameTests.quests(h);
        var quest = quests.save(category, NpcStoryGameTests.newQuest("GtConvQ", EnumQuestCompletion.Instant,
                NpcStoryGameTests.objective(EnumQuestTask.MANUAL, "GtConvQ", 1)));
        done.getData(NpcAttachments.QUEST_DATA).markFinished(quest.id, 0L);
        conversation(h, a, line(0, "one", "GtConvG", 0) + "," + line(1, "two", "GtConvG", 10),
                ", ConversationQuest:" + quest.id);
        h.succeedWhen(() -> {
            h.assertTrue(messages.contains("GtConvG: two"), "the last line is said: " + messages);
            h.assertTrue(fresh.getData(NpcAttachments.QUEST_DATA).active().containsKey(quest.id),
                    "the quest starts after the last line");
            h.assertFalse(done.getData(NpcAttachments.QUEST_DATA).active().containsKey(quest.id),
                    "a player who finished it does not get it again");
            NpcStoryGameTests.removePlayer(h, fresh);
            NpcStoryGameTests.removePlayer(h, done);
            quests.deleteCategory(category);
        });
    }

    private static void conversationStopsWhenSpeakerFights(GameTestHelper h) {
        var a = speaker(h, "GtConvH", 0, 0);
        var b = speaker(h, "GtConvI", 3, 0);
        conversation(h, a, line(0, "one", "GtConvH", 0) + "," + line(1, "two", "GtConvI", 20) + ","
                + line(2, "three", "GtConvH", 10), "");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = listener(h, "GtConvP8", 6, 0, messages);
        long[] attackedAt = {-1};
        h.succeedWhen(() -> {
            long now = h.getLevel().getGameTime();
            if (attackedAt[0] < 0) {
                h.assertTrue(messages.contains("GtConvH: one"), "waiting for the first line: " + messages);
                b.setAttacking(true);
                attackedAt[0] = now;
            }
            // longer than the line delay, shorter than the 40 ticks after which the combat handler drops the fight
            h.assertTrue(now - attackedAt[0] >= 30, "waiting after the attack");
            h.assertFalse(messages.contains("GtConvI: two") || messages.contains("GtConvH: three"),
                    "the rest is not said: " + messages);
            NpcStoryGameTests.removePlayer(h, player);
        });
    }

    private static void conversationOldModeIntLoads(GameTestHelper h) {
        var npc = speaker(h, "GtConvJ", 0, 0);
        conversation(h, npc, line(0, "hi", "GtConvJ", 0), ", ConversationMode:1");
        CompoundTag saved = NpcGameTests.saveNpc(h, npc);
        h.assertTrue(saved.get("ConversationMode") instanceof ByteTag, "saved as a boolean: " + saved.get("ConversationMode"));
        h.assertTrue(saved.getBooleanOr("ConversationMode", false), "an old int 1 is mode on");
        h.assertValueEqual(20, saved.getIntOr("ConversationDelay", -1), "delay kept");
        h.succeed();
    }

    // ---- item giver ----

    /** One {@code igJobInventory} entry in the 1.21.11 item form. */
    private static String giverItem(int slot, String id, int count) {
        return "{Slot:" + slot + ", id:\"minecraft:" + id + "\", count:" + count + "}";
    }

    /**
     * An item giver named {@code name} at {@code offset(dx, dz)} with its own id, the line "Have these {player}" and
     * {@code items} ({@link #giverItem} entries); {@code extra} is added to the patch (", key:value...").
     */
    private static EntityCustomNpc giver(GameTestHelper h, String name, double dx, double dz, int id, int cooldownType,
            int method, int cooldown, String items, String extra) {
        var npc = NpcCombatGameTests.npc(h, dx, dz);
        npc.display.setName(name);
        merge(h, npc, "{NpcJob:4, ItemGiverId:" + id + ", igCooldownType:" + cooldownType + ", igGivingMethod:" + method
                + ", igCooldown:" + cooldown + ", igLines:[{Line:\"Have these {player}\"}],"
                + " igJobInventory:{NpcMiscInv:[" + items + "], NpcMiscInvSize:9}" + extra + "}");
        return npc;
    }

    private static JobItemGiver giverJob(EntityCustomNpc npc) {
        return (JobItemGiver) npc.job();
    }

    /** A survival player at {@code offset(dx, dz)} whose system messages go to {@code messages}. */
    private static ServerPlayer visitor(GameTestHelper h, String name, double dx, double dz, List<String> messages) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name, c -> messages.add(c.getString()));
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(dx, dz)));
        return player;
    }

    private static long count(ServerPlayer player, net.minecraft.world.item.Item item) {
        return CostItems.count(player.getInventory(), item);
    }

    private static PlayerItemGiverData giverData(ServerPlayer player) {
        return player.getData(NpcAttachments.ITEM_GIVER_DATA);
    }

    private static long saidBy(List<String> messages, String npcName) {
        return messages.stream().filter(m -> m.startsWith(npcName + ": ")).count();
    }

    private static void itemGiverGivesAll(GameTestHelper h) {
        giver(h, "GtGiverA", 0, 0, 900001, 0, 1, 600,
                giverItem(0, "apple", 2) + "," + giverItem(1, "stick", 3), "");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = visitor(h, "GtGiverP1", 2, 0, messages);
        h.succeedWhen(() -> {
            h.assertValueEqual(2L, count(player, Items.APPLE), "apples given");
            h.assertValueEqual(3L, count(player, Items.STICK), "sticks given");
            h.assertTrue(messages.contains("GtGiverA: Have these GtGiverP1"), "the line is said: " + messages);
            h.assertValueEqual(1L, saidBy(messages, "GtGiverA"), "one line: " + messages);
            h.assertTrue(giverData(player).time(900001).isPresent(), "the gift is recorded");
            NpcStoryGameTests.removePlayer(h, player);
        });
    }

    private static void itemGiverRandomGivesOne(GameTestHelper h) {
        giver(h, "GtGiverB", 0, 0, 900002, 0, 0, 600,
                giverItem(0, "apple", 2) + "," + giverItem(2, "stick", 3), "");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = visitor(h, "GtGiverP2", 2, 0, messages);
        h.succeedWhen(() -> {
            h.assertTrue(giverData(player).time(900002).isPresent(), "waiting for the gift");
            long apples = count(player, Items.APPLE);
            long sticks = count(player, Items.STICK);
            h.assertTrue(apples == 2 && sticks == 0 || apples == 0 && sticks == 3,
                    "one of the stacks: " + apples + " apples, " + sticks + " sticks");
            NpcStoryGameTests.removePlayer(h, player);
        });
    }

    private static void itemGiverRemainingSkipsOwned(GameTestHelper h) {
        giver(h, "GtGiverC", 0, 0, 900003, 0, 2, 600,
                giverItem(0, "apple", 2) + "," + giverItem(1, "stick", 3), "");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = visitor(h, "GtGiverP3", 2, 0, messages);
        player.getInventory().add(new ItemStack(Items.APPLE));
        h.succeedWhen(() -> {
            h.assertValueEqual(3L, count(player, Items.STICK), "the stack the player lacks is given");
            h.assertValueEqual(1L, count(player, Items.APPLE), "the owned item is not given again");
            NpcStoryGameTests.removePlayer(h, player);
        });
    }

    private static void itemGiverNotOwnedAnyRefusesOwner(GameTestHelper h) {
        giver(h, "GtGiverD", 0, 0, 900004, 0, 3, 600,
                giverItem(0, "apple", 2) + "," + giverItem(1, "stick", 3), "");
        List<String> ownerMessages = new ArrayList<>();
        List<String> freshMessages = new ArrayList<>();
        ServerPlayer owner = visitor(h, "GtGiverP4", 2, 0, ownerMessages);
        owner.getInventory().add(new ItemStack(Items.STICK));
        ServerPlayer fresh = visitor(h, "GtGiverP5", 0, 2, freshMessages);
        h.succeedWhen(() -> {
            h.assertValueEqual(2L, count(fresh, Items.APPLE), "a player owning none gets all: apples");
            h.assertValueEqual(3L, count(fresh, Items.STICK), "a player owning none gets all: sticks");
            // both were offered at the same check
            h.assertValueEqual(0L, count(owner, Items.APPLE), "the owner gets nothing");
            h.assertValueEqual(1L, count(owner, Items.STICK), "the owner keeps only their own stick");
            h.assertFalse(giverData(owner).time(900004).isPresent(), "no record for the owner");
            h.assertValueEqual(0L, saidBy(ownerMessages, "GtGiverD"), "nothing said to the owner: " + ownerMessages);
            NpcStoryGameTests.removePlayer(h, owner);
            NpcStoryGameTests.removePlayer(h, fresh);
        });
    }

    /** Fixed 1.12.2 bug: index 0 was skipped, so a chained giver never gave. */
    private static void itemGiverChainedStartsAtFirstSlot(GameTestHelper h) {
        giver(h, "GtGiverE", 0, 0, 900005, 0, 4, 0,
                giverItem(0, "apple", 1) + "," + giverItem(1, "stick", 1) + "," + giverItem(2, "bread", 1), "");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = visitor(h, "GtGiverP6", 2, 0, messages);
        h.startSequence()
                .thenWaitUntil(() -> h.assertValueEqual(1L, count(player, Items.APPLE), "first visit: slot 0"))
                .thenExecute(() -> {
                    h.assertValueEqual(0L, count(player, Items.STICK), "only slot 0 on the first visit");
                    h.assertValueEqual(1, giverData(player).index(900005), "index advanced");
                    player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(12, 0)));
                })
                .thenIdle(25)
                .thenExecute(() -> player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(2, 0))))
                .thenWaitUntil(() -> h.assertValueEqual(1L, count(player, Items.STICK), "next visit: slot 1"))
                .thenExecute(() -> {
                    h.assertValueEqual(1L, count(player, Items.APPLE), "slot 0 not given again");
                    h.assertValueEqual(0L, count(player, Items.BREAD), "slot 2 not yet");
                    h.assertValueEqual(2, giverData(player).index(900005), "index advanced again");
                    NpcStoryGameTests.removePlayer(h, player);
                })
                .thenSucceed();
    }

    /** Review Focus 1: a player standing by a timer giver gets one gift; leaving and returning is still refused. */
    private static void itemGiverGivesOnceWhileStanding(GameTestHelper h) {
        giver(h, "GtGiverF", 0, 0, 900006, 0, 1, 600, giverItem(0, "apple", 2), "");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = visitor(h, "GtGiverP7", 2, 0, messages);
        h.startSequence()
                .thenWaitUntil(() -> h.assertValueEqual(2L, count(player, Items.APPLE), "the gift"))
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertValueEqual(2L, count(player, Items.APPLE), "one gift while standing 100 ticks");
                    player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(12, 0)));
                })
                .thenIdle(25)
                .thenExecute(() -> player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(2, 0))))
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertValueEqual(2L, count(player, Items.APPLE), "back within the cooldown: refused");
                    h.assertValueEqual(1L, saidBy(messages, "GtGiverF"), "one line: " + messages);
                    NpcStoryGameTests.removePlayer(h, player);
                })
                .thenSucceed();
    }

    /** Ruling P2: the day change is the record set to the day before (the game time cannot be advanced). */
    private static void itemGiverOnceAndDaily(GameTestHelper h) {
        var once = giver(h, "GtGiverG", 0, 0, 900007, 1, 1, 0, giverItem(0, "apple", 1), "");
        var daily = giver(h, "GtGiverH", 0, 4, 900008, 2, 1, 0, giverItem(0, "stick", 1), "");
        // out of the 3-block offer range: only the offers below
        ServerPlayer player = visitor(h, "GtGiverP8", 8, 2, new ArrayList<>());
        try {
            h.assertTrue(giverJob(once).offer(player), "once: the first visit is given");
            h.assertFalse(giverJob(once).offer(player), "once: the second visit is refused");
            h.assertValueEqual(1L, count(player, Items.APPLE), "once: one apple");

            h.assertTrue(giverJob(daily).offer(player), "daily: the first visit is given");
            h.assertFalse(giverJob(daily).offer(player), "daily: refused the same day");
            long today = h.getLevel().getGameTime() / 24000L;
            h.assertValueEqual(today, giverData(player).time(900008).orElse(-1L), "daily: recorded as the day");
            giverData(player).setTime(900008, today - 1);
            h.assertTrue(giverJob(daily).offer(player), "daily: given on a later day");
            h.assertValueEqual(2L, count(player, Items.STICK), "daily: two sticks");
            h.assertValueEqual(today, giverData(player).time(900008).orElse(-1L), "daily: recorded as today");
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    /** Review Focus 1: no free slot for every stack → nothing given and no cooldown recorded. */
    private static void itemGiverFullInventoryKeepsCooldown(GameTestHelper h) {
        var npc = giver(h, "GtGiverI", 0, 0, 900009, 0, 1, 600,
                giverItem(0, "apple", 2) + "," + giverItem(1, "stick", 3), "");
        List<String> messages = new ArrayList<>();
        ServerPlayer player = visitor(h, "GtGiverP9", 8, 2, messages);
        try {
            for (int i = 0; i < 35; i++) {
                player.getInventory().setItem(i, new ItemStack(Items.DIRT));
            }
            h.assertFalse(giverJob(npc).offer(player), "one free slot for two stacks: refused");
            h.assertValueEqual(0L, count(player, Items.APPLE), "nothing given");
            h.assertFalse(giverData(player).time(900009).isPresent(), "no cooldown recorded");
            h.assertValueEqual(0L, saidBy(messages, "GtGiverI"), "nothing said: " + messages);

            player.getInventory().setItem(0, ItemStack.EMPTY);
            h.assertTrue(giverJob(npc).offer(player), "two free slots: given");
            h.assertValueEqual(2L, count(player, Items.APPLE), "apples given");
            h.assertValueEqual(3L, count(player, Items.STICK), "sticks given");
            h.assertTrue(giverData(player).time(900009).isPresent(), "recorded after the gift");
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void itemGiverAvailabilityAndSight(GameTestHelper h) {
        giver(h, "GtGiverJ", 0, 0, 900010, 0, 1, 600, giverItem(0, "apple", 1),
                ", igAvailability:{AvailabilityPlayerNames:[{Name:\"GtGiverP11\", Availability:1}]}");
        for (int z = -2; z <= 2; z++) {
            for (int y = 0; y <= 3; y++) {
                h.setBlock(CENTER.offset(-1, y, z), Blocks.STONE);
            }
        }
        List<String> messages = new ArrayList<>();
        ServerPlayer seen = visitor(h, "GtGiverP10", 2, 0, messages);
        ServerPlayer excluded = visitor(h, "GtGiverP11", 0, 2, messages);
        ServerPlayer hidden = visitor(h, "GtGiverP12", -2, 0, messages);
        h.succeedWhen(() -> {
            h.assertValueEqual(1L, count(seen, Items.APPLE), "an available player in sight gets the gift");
            // all three were checked at the same time
            h.assertValueEqual(0L, count(excluded, Items.APPLE), "a player failing the availability gets nothing");
            h.assertValueEqual(0L, count(hidden, Items.APPLE), "a player behind a wall gets nothing");
            h.assertFalse(giverData(excluded).time(900010).isPresent(), "no record for the excluded player");
            h.assertFalse(giverData(hidden).time(900010).isPresent(), "no record for the hidden player");
            NpcStoryGameTests.removePlayer(h, seen);
            NpcStoryGameTests.removePlayer(h, excluded);
            NpcStoryGameTests.removePlayer(h, hidden);
        });
    }

    /** Own environment: two new givers take the next ids from a fresh {@code customnpcs_global}. */
    private static void itemGiverIdAssignedOnFirstTick(GameTestHelper h) {
        var a = NpcCombatGameTests.npc(h, 0, 0);
        var b = NpcCombatGameTests.npc(h, 3, 0);
        merge(h, a, "{NpcJob:4, ItemGiverId:0}");
        merge(h, b, "{NpcJob:4, ItemGiverId:0}");
        h.assertValueEqual(0, giverJob(a).itemGiverId(), "no id before the first tick");
        h.succeedWhen(() -> {
            int idA = giverJob(a).itemGiverId();
            int idB = giverJob(b).itemGiverId();
            h.assertTrue(idA > 0 && idB > 0, "ids assigned: " + idA + ", " + idB);
            h.assertTrue(idA != idB, "different ids: " + idA);
            h.assertValueEqual(java.util.Set.of(1, 2), java.util.Set.of(idA, idB), "the fresh counter's first ids");
            h.assertValueEqual(idA, NpcGameTests.saveNpc(h, a).getIntOr("ItemGiverId", -1), "the id is saved");
        });
    }

    /** Review Focus 1: the record is in the player file; a re-login does not reset the cooldown. */
    private static void itemGiverRecordSurvivesRelogin(GameTestHelper h) {
        var npc = giver(h, "GtGiverK", 0, 0, 900011, 0, 1, 600, giverItem(0, "apple", 1), "");
        UUID uuid = UUID.randomUUID();
        List<String> messages = new ArrayList<>();
        ServerPlayer first = NpcCommandGameTests.survivalServerPlayer(h, "GtGiverP13", uuid, c -> messages.add(c.getString()));
        first.snapTo(h.absoluteVec(NpcCombatGameTests.offset(2, 0)));
        ServerPlayer[] again = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertValueEqual(1L, count(first, Items.APPLE), "the gift"))
                .thenExecute(() -> NpcStoryGameTests.removePlayer(h, first))
                .thenIdle(25)
                .thenExecute(() -> {
                    again[0] = NpcCommandGameTests.returningSurvivalPlayer(h, "GtGiverP13", uuid, c -> {});
                    again[0].snapTo(h.absoluteVec(NpcCombatGameTests.offset(2, 0)));
                    h.assertTrue(giverData(again[0]).time(900011).isPresent(), "the record was loaded");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertValueEqual(1L, count(again[0], Items.APPLE), "the revisit is refused");
                    h.assertFalse(giverJob(npc).offer(again[0]), "still in the cooldown");
                    NpcStoryGameTests.removePlayer(h, again[0]);
                })
                .thenSucceed();
    }

    /** Lossless: the 1.12.2 keys are written back as read, items in the {@code NpcMiscInv} form. */
    private static void itemGiverKeysRoundTrip(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        String patch = "{NpcJob:4, ItemGiverId:900012, igCooldownType:2, igGivingMethod:4, igCooldown:30,"
                + " igLines:[{Line:\"a\"}, {Line:\"b\"}], igJobInventory:{NpcMiscInv:[{Slot:3, id:\"minecraft:apple\","
                + " count:5}, {Slot:8, id:\"gtmissing:gadget\", count:1}], NpcMiscInvSize:9},"
                + " igAvailability:{AvailabilityPlayerNames:[{Name:\"GtGiverNobody\", Availability:1}]}}";
        merge(h, npc, patch);
        h.assertValueEqual(JobType.ITEM_GIVER, npc.job().type(), "item giver");
        CompoundTag saved = NpcGameTests.saveNpc(h, npc);
        CompoundTag expected = snbt(patch);
        expected.remove("igAvailability");
        assertKept(h, expected, saved);
        h.assertValueEqual("GtGiverNobody", saved.getCompoundOrEmpty("igAvailability").getListOrEmpty("AvailabilityPlayerNames")
                .getCompoundOrEmpty(0).getStringOr("Name", ""), "availability kept");
        assertKept(h, expected, NpcGameTests.saveNpc(h, NpcGameTests.loadNpc(h, saved)));
        h.succeed();
    }

    /** {@code global.dat} raises the counter; never lowers it; an unreadable file is skipped. */
    private static void globalDatRaisesCounter(GameTestHelper h) {
        java.nio.file.Path root = NpcStoryGameTests.privateRoot(h, "global_dat_raises_counter");
        try {
            CompoundTag tag = CloneText.parse(fixture("global.dat.json"));
            java.nio.file.Files.createDirectories(root);
            net.minecraft.nbt.NbtIo.writeCompressed(tag, root.resolve("global.dat"));

            GlobalData fresh = new GlobalData();
            h.assertTrue(LegacyWorldImport.importGlobal(fresh, root), "imported");
            h.assertValueEqual(42, fresh.nextItemGiverId(), "the next id after 41");

            GlobalData ahead = new GlobalData();
            for (int i = 0; i < 50; i++) {
                ahead.nextItemGiverId();
            }
            LegacyWorldImport.importGlobal(ahead, root);
            h.assertValueEqual(51, ahead.nextItemGiverId(), "a higher counter is kept");

            java.nio.file.Files.writeString(root.resolve("global.dat"), "not gzip nbt");
            GlobalData unread = new GlobalData();
            h.assertFalse(LegacyWorldImport.importGlobal(unread, root), "an unreadable file is skipped");
            h.assertValueEqual(1, unread.nextItemGiverId(), "the counter is untouched");
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } catch (CloneText.ParseException e) {
            throw new IllegalStateException(e);
        } finally {
            NpcStoryGameTests.deleteTree(root);
        }
        h.succeed();
    }

    /** Exit-style: a 1.12.2 clone of an item giver gives its upgraded item ({@code minecraft:log} 1 → spruce log). */
    private static void legacyItemGiverCloneGivesUpgradedItem(GameTestHelper h) {
        Vec3 source = NpcCombatGameTests.offset(0, 0);
        var store = CloneStore.of(h.getLevel().getServer());
        List<String> messages = new ArrayList<>();
        try {
            var dir = h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("customnpcs/clones/9");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.writeString(dir.resolve("GtJobGiverClone.json"), fixture("item_giver_clone.txt"));
            var run = NpcCommandGameTests.run(h, source, "noppes clone spawn GtJobGiverClone 9");
            h.assertValueEqual(1, run.result(), "spawn: " + run.error());
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            store.delete(9, "GtJobGiverClone");
        }
        ServerPlayer player = visitor(h, "GtGiverP14", 2, 0, messages);
        h.succeedWhen(() -> {
            h.assertValueEqual(1L, count(player, Items.SPRUCE_LOG), "the upgraded log is given");
            h.assertTrue(messages.contains("GtGiverClone: Take this GtGiverP14"), "the clone's line: " + messages);
            NpcStoryGameTests.removePlayer(h, player);
        });
    }

    // ---- chunk loader ----

    /** A chunk loader (NpcJob 8) at {@code offset(dx, dz)}. */
    private static EntityCustomNpc chunkLoader(GameTestHelper h, double dx, double dz, String playerName) {
        var npc = NpcCombatGameTests.npc(h, dx, dz);
        merge(h, npc, "{NpcJob:8}");
        // Only this test's own player counts: a neighbouring test's player may be within 48 blocks.
        ((JobChunkLoader) npc.job()).watchOnly(player -> player.getName().getString().equals(playerName));
        return npc;
    }

    /** The 3x3 chunks around the NPC's chunk. */
    private static java.util.Set<net.minecraft.world.level.ChunkPos> around(EntityCustomNpc npc) {
        var centre = npc.chunkPosition();
        var set = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (int u = -1; u <= 1; u++) {
            for (int v = -1; v <= 1; v++) {
                set.add(new net.minecraft.world.level.ChunkPos(centre.x + u, centre.z + v));
            }
        }
        return set;
    }

    /** True when the chunk holds the entity ticket of the chunk loader controller (any owner). */
    private static boolean forced(GameTestHelper h, net.minecraft.world.level.ChunkPos pos) {
        return NpcChunkTickets.isForced(h.getLevel(), pos);
    }

    private static void chunkLoaderForces3x3AfterPlayerSeen(GameTestHelper h) {
        var npc = chunkLoader(h, 0, 0, "GtChunkSeen");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtChunkSeen");
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(300, 300)));
        try {
            h.runAfterDelay(30, () -> {
                try {
                    h.assertTrue(NpcChunkTickets.held(npc.getUUID()).isEmpty(), "no player near: nothing claimed");
                    h.assertValueEqual(-1L, ((JobChunkLoader) npc.job()).lastSeen(), "never seen");
                    player.snapTo(npc.getX() + 20, npc.getY(), npc.getZ());
                    h.succeedWhen(() -> {
                        h.assertValueEqual(around(npc), NpcChunkTickets.held(npc.getUUID()), "the 3x3 is claimed");
                        for (var pos : around(npc)) {
                            h.assertTrue(forced(h, pos), "forced " + pos);
                        }
                        h.assertTrue(((JobChunkLoader) npc.job()).lastSeen() > 0, "seen");
                    });
                } catch (RuntimeException | Error e) {
                    NpcStoryGameTests.removePlayer(h, player);
                    throw e;
                }
            });
        } catch (RuntimeException | Error e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void chunkLoaderReleasesAfterTimeout(GameTestHelper h) {
        var npc = chunkLoader(h, 0, 0, "GtChunkTimeout");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtChunkTimeout");
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(2, 2)));
        boolean[] expired = {false};
        h.succeedWhen(() -> {
            try {
                if (!expired[0]) {
                    h.assertValueEqual(around(npc), NpcChunkTickets.held(npc.getUUID()), "claimed first");
                    player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(300, 300)));
                    long old = System.currentTimeMillis() - JobChunkLoader.TIMEOUT_MILLIS - 1;
                    merge(h, npc, "{ChunkPlayerLastSeen:" + old + "L}");
                    expired[0] = true;
                }
                h.assertTrue(NpcChunkTickets.held(npc.getUUID()).isEmpty(), "released after the timeout");
                for (var pos : around(npc)) {
                    h.assertTrue(!NpcChunkTickets.ownsTicket(h.getLevel(), npc.getUUID(), pos), "ticket gone " + pos);
                }
            } finally {
                if (expired[0]) {
                    NpcStoryGameTests.removePlayer(h, player);
                }
            }
        });
    }

    private static void chunkLoaderFollowsNpc(GameTestHelper h) {
        // From one edge of the arena to the other, 32 blocks: exactly two chunks (outside it, a neighbouring test
        // clears the NPC).
        var npc = chunkLoader(h, -16, 0, "GtChunkFollow");
        npc.setNoGravity(true);
        npc.setInvulnerable(true);
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtChunkFollow");
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(-14, 2)));
        var first = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        var second = new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        boolean[] moved = {false};
        try {
            h.succeedWhen(() -> {
                try {
                    if (!moved[0]) {
                        h.assertValueEqual(around(npc), NpcChunkTickets.held(npc.getUUID()), "claimed first");
                        first.addAll(around(npc));
                        npc.teleportTo(npc.getX() + 32, npc.getY(), npc.getZ());
                        h.assertTrue(!npc.isRemoved(), "still there");
                        player.snapTo(npc.getX(), npc.getY(), npc.getZ());
                        second.addAll(around(npc));
                        moved[0] = true;
                    }
                    h.assertValueEqual(second, NpcChunkTickets.held(npc.getUUID()), "the new 3x3 is claimed ");
                    for (var pos : second) {
                        h.assertTrue(forced(h, pos), "new chunk forced " + pos);
                    }
                    for (var pos : first) {
                        if (!second.contains(pos)) {
                            h.assertTrue(!NpcChunkTickets.ownsTicket(h.getLevel(), npc.getUUID(), pos),
                                    "left behind and released " + pos);
                        }
                    }
                } finally {
                    if (moved[0]) {
                        NpcStoryGameTests.removePlayer(h, player);
                    }
                }
            });
        } catch (RuntimeException | Error e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void chunkLoaderReleasesOnRemoval(GameTestHelper h) {
        var discarded = chunkLoader(h, -6, -6, "GtChunkRemoval");
        var killedNpc = chunkLoader(h, -3, -6, "GtChunkRemoval");
        var changed = chunkLoader(h, 0, -6, "GtChunkRemoval");
        var disabled = chunkLoader(h, 3, -6, "GtChunkRemoval");
        var cycle = chunkLoader(h, 6, -6, "GtChunkRemoval");
        cycle.stats.setSpawnCycle(3);
        var all = List.of(discarded, killedNpc, changed, disabled, cycle);
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtChunkRemoval");
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(0, 0)));
        boolean[] done = {false};
        h.succeedWhen(() -> {
            try {
                if (!done[0]) {
                    for (var npc : all) {
                        h.assertValueEqual(around(npc), NpcChunkTickets.held(npc.getUUID()), "claimed " + npc.getUUID());
                    }
                    done[0] = true;
                    discarded.discard();
                    NpcDeathGameTests.kill(h, killedNpc);
                    merge(h, changed, "{NpcJob:0}");
                    disabled.ai.setAiDisabled(true);
                    NpcDeathGameTests.kill(h, disabled);
                    NpcDeathGameTests.kill(h, cycle);
                }
                for (var npc : all) {
                    h.assertTrue(NpcChunkTickets.held(npc.getUUID()).isEmpty(), "released " + npc.getUUID());
                    for (var pos : around(npc)) {
                        h.assertTrue(!NpcChunkTickets.ownsTicket(h.getLevel(), npc.getUUID(), pos), "ticket gone " + pos);
                    }
                }
            } finally {
                if (done[0]) {
                    NpcStoryGameTests.removePlayer(h, player);
                }
            }
        });
    }

    /**
     * The real order: validation inherits the saved tickets inside {@code loadLevel}, then {@code ServerStartingEvent}
     * fires {@code serverStarted}. The inherited ticket must still be tracked, and the sweep must release it.
     */
    private static void inheritedTicketSurvivesServerStart(GameTestHelper h) {
        var level = h.getLevel();
        var server = level.getServer();
        UUID orphan = UUID.randomUUID();
        var chunk = new net.minecraft.world.level.ChunkPos(1_000_000 + h.getLevel().random.nextInt(100_000), 2_000_000);
        NpcChunkTickets.CONTROLLER.forceChunk(level, orphan, chunk.x, chunk.z, true, false);
        try {
            NpcChunkTickets.inherit(level.dimension(), orphan, java.util.Set.of(chunk)); // what validate does
            NpcChunkTickets.serverStarted(server); // ServerStartingEvent, after validation
            h.assertValueEqual(java.util.Set.of(chunk.toLong()), NpcChunkTickets.held(orphan).stream()
                    .map(net.minecraft.world.level.ChunkPos::toLong).collect(java.util.stream.Collectors.toSet()),
                    "the inherited ticket is still tracked after server start");
            NpcChunkTickets.sweep(server, JobChunkLoader.STALE_TICKS + 5, 0);
            h.assertTrue(!NpcChunkTickets.isForced(level, chunk), "the sweep released the inherited ticket");
            h.assertTrue(NpcChunkTickets.held(orphan).isEmpty(), "forgotten after the sweep");
        } finally {
            NpcChunkTickets.CONTROLLER.forceChunk(level, orphan, chunk.x, chunk.z, false, false);
            NpcChunkTickets.release(server, orphan);
        }
        h.succeed();
    }

    private static void staleTicketReleasedAfterStart(GameTestHelper h) {
        var level = h.getLevel();
        var server = level.getServer();
        UUID orphan = UUID.randomUUID();
        // A chunk of its own, far from every test, so that no other ticket can hold it.
        var chunk = new net.minecraft.world.level.ChunkPos(1_000_000 + h.getLevel().random.nextInt(100_000), 1_000_000);
        // A ticket as the controller's validation would have inherited it from the saved world.
        NpcChunkTickets.CONTROLLER.forceChunk(level, orphan, chunk.x, chunk.z, true, false);
        NpcChunkTickets.inherit(level.dimension(), orphan, java.util.Set.of(chunk));
        try {
            h.assertTrue(NpcChunkTickets.isForced(level, chunk), "ticket exists");
            NpcChunkTickets.sweep(server, 100, 0);
            h.assertTrue(NpcChunkTickets.isForced(level, chunk), "kept before " + JobChunkLoader.STALE_TICKS);
            NpcChunkTickets.sweep(server, JobChunkLoader.STALE_TICKS + 5, 10);
            h.assertTrue(NpcChunkTickets.isForced(level, chunk), "kept: only 595 ticks since a later start");
            NpcChunkTickets.sweep(server, JobChunkLoader.STALE_TICKS + 5, 0);
            h.assertTrue(!NpcChunkTickets.isForced(level, chunk), "released after the window");
            h.assertTrue(NpcChunkTickets.held(orphan).isEmpty(), "forgotten");
        } finally {
            NpcChunkTickets.CONTROLLER.forceChunk(level, orphan, chunk.x, chunk.z, false, false);
            NpcChunkTickets.release(server, orphan);
        }
        h.succeed();
    }

    private static void futureLastSeenReadsAsNow(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        long before = System.currentTimeMillis();
        merge(h, npc, "{NpcJob:8, ChunkPlayerLastSeen:" + (before + 86_400_000L) + "L}");
        long seen = ((JobChunkLoader) npc.job()).lastSeen();
        h.assertTrue(seen >= before && seen <= System.currentTimeMillis(), "a future time reads as now: " + seen);
        merge(h, npc, "{NpcJob:8, ChunkPlayerLastSeen:-1L}");
        h.assertValueEqual(-1L, ((JobChunkLoader) npc.job()).lastSeen(), "never stays never");
        merge(h, npc, "{NpcJob:8, ChunkPlayerLastSeen:12345L}");
        h.assertValueEqual(12345L, ((JobChunkLoader) npc.job()).lastSeen(), "a past time is kept");
        h.assertValueEqual(12345L, NpcGameTests.saveNpc(h, npc).getLongOr("ChunkPlayerLastSeen", 0L), "saved");
        h.succeed();
    }

    // ---- farmer ----

    /** A farmer (NpcJob 11) at {@code offset(dx, dz)} with {@code Range:4}, standing and returning home. */
    private static EntityCustomNpc farmer(GameTestHelper h, double dx, double dz, int mode) {
        var npc = NpcCombatGameTests.npc(h, dx, dz);
        merge(h, npc, "{NpcJob:11, JobChestMode:" + mode + ", Range:4}");
        npc.ai.setReturnToStart(true);
        h.assertValueEqual(JobType.FARMER, npc.job().type(), "farmer job");
        return npc;
    }

    private static net.minecraft.core.BlockPos at(int dx, int dz) {
        return new net.minecraft.core.BlockPos(CENTER.getX() + dx, CENTER.getY(), CENTER.getZ() + dz);
    }

    /** Wet farmland under {@code pos} and a wheat crop of {@code age} on it. */
    private static void wheat(GameTestHelper h, net.minecraft.core.BlockPos pos, int age) {
        h.setBlock(pos.below(), Blocks.FARMLAND.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7));
        h.setBlock(pos, Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, age));
    }

    private static int wheatAge(GameTestHelper h, net.minecraft.core.BlockPos pos) {
        var state = h.getBlockState(pos);
        return state.is(Blocks.WHEAT) ? state.getValue(net.minecraft.world.level.block.CropBlock.AGE) : -1;
    }

    private static long inChest(GameTestHelper h, net.minecraft.core.BlockPos pos, net.minecraft.world.item.Item item) {
        var chest = h.getBlockEntity(pos, net.minecraft.world.level.block.entity.ChestBlockEntity.class);
        long total = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            if (chest.getItem(i).is(item)) {
                total += chest.getItem(i).getCount();
            }
        }
        return total;
    }

    private static List<net.minecraft.world.entity.item.ItemEntity> itemsNear(GameTestHelper h, EntityCustomNpc npc,
            net.minecraft.world.item.Item item) {
        return h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                npc.getBoundingBox().inflate(4.0d), entity -> entity.getItem().is(item));
    }

    /** True when a goal of {@code type} is running on the NPC's goal selector. */
    private static boolean running(EntityCustomNpc npc, Class<? extends net.minecraft.world.entity.ai.goal.Goal> type) {
        for (WrappedGoal goal : npc.goalSelector.getAvailableGoals()) {
            if (goal.isRunning() && type.isInstance(goal.getGoal())) {
                return true;
            }
        }
        return false;
    }

    private static void farmerHarvestsRipeWheatIntoChest(GameTestHelper h) {
        var npc = farmer(h, 0, 0, 1);
        var crop = at(2, 0);
        var chest = at(-2, 0);
        wheat(h, crop, 7);
        h.setBlock(chest, Blocks.CHEST);
        ((noppes.npcs.roles.JobFarmer) npc.job()).scanNow();
        h.succeedWhen(() -> {
            h.assertTrue(wheatAge(h, crop) >= 0 && wheatAge(h, crop) < 7, "the crop is replanted unripe: " + wheatAge(h, crop));
            h.assertTrue(inChest(h, chest, Items.WHEAT) >= 1, "the chest holds wheat");
        });
    }

    private static void farmerHarvestsOnce(GameTestHelper h) {
        var npc = farmer(h, 0, 0, 1);
        var crop = at(2, 0);
        var chest = at(-2, 0);
        wheat(h, crop, 7);
        h.setBlock(chest, Blocks.CHEST);
        ((noppes.npcs.roles.JobFarmer) npc.job()).scanNow();
        h.runAfterDelay(320, () -> {
            h.assertValueEqual(1L, inChest(h, chest, Items.WHEAT), "exactly one harvest's wheat in the chest");
            h.assertTrue(wheatAge(h, crop) >= 0 && wheatAge(h, crop) <= 2, "the crop stays young: " + wheatAge(h, crop));
            h.assertTrue(((noppes.npcs.roles.JobFarmer) npc.job()).holding().isEmpty(), "nothing carried");
            h.assertTrue(itemsNear(h, npc, Items.WHEAT).isEmpty(), "nothing dropped");
            h.succeed();
        });
    }

    private static void farmerLeavesUnripe(GameTestHelper h) {
        var npc = farmer(h, 0, 0, 1);
        var ripe = at(-3, 0);
        var young = at(2, 0);
        var chest = at(0, 3);
        wheat(h, ripe, 7);
        wheat(h, young, 3);
        h.setBlock(chest, Blocks.CHEST);
        ((noppes.npcs.roles.JobFarmer) npc.job()).scanNow();
        h.succeedWhen(() -> {
            h.assertTrue(inChest(h, chest, Items.WHEAT) >= 1, "the ripe crop was harvested");
            h.assertTrue(wheatAge(h, young) >= 3 && wheatAge(h, young) < 7, "the unripe crop is untouched: " + wheatAge(h, young));
        });
    }

    private static void farmerDropAndDiscardModes(GameTestHelper h) {
        var dropper = farmer(h, -10, -10, 2);
        var dropCrop = at(-8, -10);
        var discarder = farmer(h, 10, 10, 0);
        var discardCrop = at(12, 10);
        wheat(h, dropCrop, 7);
        wheat(h, discardCrop, 7);
        ((noppes.npcs.roles.JobFarmer) dropper.job()).scanNow();
        ((noppes.npcs.roles.JobFarmer) discarder.job()).scanNow();
        h.runAfterDelay(320, () -> {
            h.assertTrue(wheatAge(h, dropCrop) < 7, "drop mode harvested");
            h.assertTrue(!itemsNear(h, dropper, Items.WHEAT).isEmpty(), "mode 2 drops the wheat at the NPC");
            h.assertTrue(wheatAge(h, discardCrop) < 7, "discard mode harvested");
            h.assertTrue(itemsNear(h, discarder, Items.WHEAT).isEmpty(), "mode 0 drops nothing");
            h.assertTrue(((noppes.npcs.roles.JobFarmer) discarder.job()).holding().isEmpty(), "mode 0 holds nothing");
            h.succeed();
        });
    }

    private static void farmerTakesMelonBesideStem(GameTestHelper h) {
        var npc = farmer(h, 0, 0, 1);
        var stem = at(2, 0);
        var melon = at(3, 0);
        var chest = at(-2, 0);
        h.setBlock(stem.below(), Blocks.FARMLAND.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7));
        h.setBlock(stem, Blocks.ATTACHED_MELON_STEM.defaultBlockState()
                .setValue(net.minecraft.world.level.block.AttachedStemBlock.FACING, net.minecraft.core.Direction.EAST));
        h.setBlock(melon, Blocks.MELON);
        h.setBlock(chest, Blocks.CHEST);
        ((noppes.npcs.roles.JobFarmer) npc.job()).scanNow();
        h.succeedWhen(() -> {
            h.assertTrue(h.getBlockState(melon).isAir(), "the melon block is gone");
            h.assertTrue(inChest(h, chest, Items.MELON) >= 1, "the melon block is in the chest");
        });
    }

    private static void farmerKeepsReturnToStart(GameTestHelper h) {
        var npc = farmer(h, 0, 0, 1);
        merge(h, npc, "{Range:12}");
        var job = (noppes.npcs.roles.JobFarmer) npc.job();
        var crop = at(3, 0);
        var chest = at(-10, 0); // far from home: a return walk would show
        wheat(h, crop, 7);
        h.setBlock(chest, Blocks.CHEST);
        job.scanNow();
        boolean[] seen = new boolean[2]; // plucked at all, walked away from home while doing so
        h.onEachTick(() -> {
            if (job.isPlucking()) {
                seen[0] = true;
                seen[1] |= npc.position().distanceTo(Vec3.atCenterOf(h.absolutePos(CENTER))) > 7.0d;
                h.assertTrue(npc.ai.isReturnToStart(), "ReturnToStart stays set while working");
                h.assertFalse(running(npc, noppes.npcs.ai.movement.NpcReturnGoal.class), "no walk home while working");
                if (!job.holding().isEmpty()) {
                    h.assertTrue(npc.getMainHandItem().is(job.holding().getItem()), "the held item is in the main hand");
                }
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(seen[0] && seen[1], "the farmer worked away from home without walking back: " + seen[0] + seen[1]);
            h.assertFalse(job.isPlucking(), "finished");
            h.assertTrue(inChest(h, chest, Items.WHEAT) >= 1, "delivered");
            h.assertTrue(NpcGameTests.saveNpc(h, npc).getBooleanOr("ReturnToStart", false), "the saved ReturnToStart is unchanged");
            h.assertTrue(npc.getMainHandItem().isEmpty(), "the hand is empty again");
            h.assertTrue(npc.isVeryNearAssignedPlace(), "walked home after it stopped carrying: " + npc.position());
        });
    }

    /** The job goal holds MOVE while the farmer works, so a wandering farmer's wander goal cannot pull it off its way. */
    private static void farmerWandererStillReachesCropAndChest(GameTestHelper h) {
        var npc = farmer(h, 0, 0, 1);
        npc.ai.setMovingType(1);
        npc.ai.setWalkingRange(10);
        npc.ai.setReturnToStart(false);
        var crop = at(6, 0);
        var chest = at(-6, 0);
        wheat(h, crop, 7);
        h.setBlock(chest, Blocks.CHEST);
        merge(h, npc, "{Range:10}");
        var job = (noppes.npcs.roles.JobFarmer) npc.job();
        job.scanNow();
        int[] idle = new int[2]; // [0] consecutive working ticks without the job goal, [1] the goal ran once
        h.onEachTick(() -> {
            boolean goalRuns = running(npc, noppes.npcs.ai.NpcJobGoal.class);
            if (goalRuns) {
                idle[1] = 1;
            }
            if (!job.isPlucking() || goalRuns) {
                idle[0] = 0;
            } else if (idle[1] == 1) {
                h.assertTrue(++idle[0] < 3, "the job goal holds the NPC while it works");
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(wheatAge(h, crop) >= 0 && wheatAge(h, crop) < 7, "harvested: " + wheatAge(h, crop));
            h.assertTrue(inChest(h, chest, Items.WHEAT) >= 1, "delivered to the chest");
        });
    }

    /** I-1: the farmer's job goal holds MOVE while it works, so it must stand down while the NPC fights. */
    private static void farmerFightsBackWhileHarvesting(GameTestHelper h) {
        var npc = farmer(h, 0, 0, 1);
        npc.advanced.setFactionId(1); // neutral: a player's hit gets through
        h.setBlock(at(-8, 0), Blocks.CHEST);
        merge(h, npc, "{Range:10, JobHolding:{id:\"minecraft:wheat\",count:1}}");
        var job = (noppes.npcs.roles.JobFarmer) npc.job();
        h.assertTrue(job.isPlucking(), "precondition: the farmer is carrying a harvest");
        var player = attacker(h, "GtFarmFight", 3, 0);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(running(npc, noppes.npcs.ai.NpcJobGoal.class), "the job goal works"))
                .thenExecute(() -> hit(h, npc, player, 1.0f))
                .thenWaitUntil(() -> {
                    h.assertTrue(running(npc, noppes.npcs.ai.attack.AbstractTacticGoal.class),
                            "the tactic goal runs while the farmer is hit");
                    h.assertTrue(job.isPlucking(), "and it runs before the harvest is delivered");
                })
                .thenExecuteFor(20, () -> {
                    h.assertTrue(running(npc, noppes.npcs.ai.attack.AbstractTacticGoal.class),
                            "the tactic goal keeps running (the job goal does not take MOVE back)");
                    h.assertFalse(running(npc, noppes.npcs.ai.NpcJobGoal.class), "the job goal stands down while it fights");
                })
                .thenExecute(() -> {
                    h.assertTrue(job.isPlucking(), "the harvest is kept for after the fight");
                    NpcStoryGameTests.removePlayer(h, player);
                })
                .thenSucceed();
    }

    private static void farmerWithoutChestDrops(GameTestHelper h) {
        var npc = farmer(h, 0, 0, 1);
        var crop = at(2, 0);
        wheat(h, crop, 7);
        ((noppes.npcs.roles.JobFarmer) npc.job()).scanNow();
        h.succeedWhen(() -> {
            h.assertTrue(wheatAge(h, crop) < 7, "harvested");
            h.assertTrue(!itemsNear(h, npc, Items.WHEAT).isEmpty(), "no chest: the wheat is dropped");
        });
    }

    private static void farmerRangeRoundTrips(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        merge(h, npc, "{NpcJob:11, JobChestMode:2, Range:40}");
        var saved = NpcGameTests.saveNpc(h, npc);
        h.assertValueEqual(32, saved.getIntOr("Range", -1), "Range clamped to 32");
        h.assertValueEqual(2, saved.getIntOr("JobChestMode", -1), "JobChestMode kept");
        merge(h, npc, "{Range:1}");
        h.assertValueEqual(2, NpcGameTests.saveNpc(h, npc).getIntOr("Range", -1), "Range clamped to 2");
        var plain = NpcCombatGameTests.npc(h, 4, 0);
        merge(h, plain, "{NpcJob:11}");
        h.assertValueEqual(16, NpcGameTests.saveNpc(h, plain).getIntOr("Range", -1), "default Range");
        h.assertValueEqual(1, NpcGameTests.saveNpc(h, plain).getIntOr("JobChestMode", -1), "default mode is chest");

        // A 1.12.2 clone: its JobHolding red_flower is upgraded to a poppy when it spawns.
        Vec3 source = NpcCombatGameTests.offset(-6, 6);
        var store = CloneStore.of(h.getLevel().getServer());
        try {
            var dir = h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("customnpcs/clones/9");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.writeString(dir.resolve("GtFarmerClone.json"), fixture("farmer_clone.txt"));
            var run = NpcCommandGameTests.run(h, source, "noppes clone spawn GtFarmerClone 9");
            h.assertValueEqual(1, run.result(), "spawn: " + run.error());
        } catch (IOException e) {
            throw new AssertionError(e);
        } finally {
            store.delete(9, "GtFarmerClone");
        }
        var clones = h.getLevel().getEntitiesOfClass(EntityCustomNpc.class, new AABB(h.absoluteVec(source), h.absoluteVec(source)).inflate(2.0d),
                other -> other.display.getName().equals("GtFarmerClone"));
        h.assertTrue(!clones.isEmpty(), "the clone spawned");
        var clone = clones.get(0);
        var job = (noppes.npcs.roles.JobFarmer) clone.job();
        h.assertTrue(job.holding().is(Items.POPPY), "the 1.12.2 item is upgraded: " + job.holding());
        h.assertValueEqual(3, job.holding().getCount(), "count kept");
        h.assertTrue(clone.getMainHandItem().is(Items.POPPY), "shown in the hand");
        var cloneSaved = NpcGameTests.saveNpc(h, clone);
        h.assertValueEqual("minecraft:poppy", cloneSaved.getCompoundOrEmpty("JobHolding").getStringOr("id", ""), "saved upgraded");
        h.assertValueEqual(16, cloneSaved.getIntOr("Range", -1), "a 1.12.2 farmer without Range gets 16");
        clone.discard();
        h.succeed();
    }

    // ---- spawner ----

    /** Clone data of a plain NPC named {@code name}, written to tab 1 of the clone store. */
    private static void spawnerClone(GameTestHelper h, String name) {
        var template = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(), new net.minecraft.core.BlockPos(2, 1, 2));
        template.display.setName(name);
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        template.saveWithoutId(out);
        template.discard();
        CompoundTag data = out.buildResult();
        data.putString("id", "customnpcs:customnpc");
        CloneStore.cleanTags(data);
        try {
            CloneStore.of(h.getLevel().getServer()).write(1, name, data);
        } catch (IOException | CloneStore.InvalidNameException e) {
            throw new AssertionError(e);
        }
    }

    private static void deleteClones(GameTestHelper h, String... names) {
        var store = CloneStore.of(h.getLevel().getServer());
        for (String name : names) {
            store.delete(1, name);
        }
    }

    private static String cloneEntry(String name) {
        return "{tab:1, name:\"" + name + "\"}";
    }

    /** A spawner (NpcJob 6) at {@code offset(dx, dz)}; {@code keys} are its 1.12.2 keys. */
    private static EntityCustomNpc spawner(GameTestHelper h, double dx, double dz, String keys) {
        var npc = NpcCombatGameTests.npc(h, dx, dz);
        npc.advanced.setFactionId(1); // neutral: a player's hit gets through
        npc.stats.setRespawnTime(1000);
        merge(h, npc, "{NpcJob:6, DespawnInReset:1b, SettingDistance:60, " + keys + "}");
        h.assertValueEqual(JobType.SPAWNER, npc.job().type(), "spawner job");
        return npc;
    }

    private static noppes.npcs.roles.JobSpawner spawnerJob(EntityCustomNpc npc) {
        return (noppes.npcs.roles.JobSpawner) npc.job();
    }

    /** A survival player beside the spawner that takes no damage (the NPCs fight back). */
    private static ServerPlayer attacker(GameTestHelper h, String name, double dx, double dz) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name);
        player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(dx, dz)));
        player.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.RESISTANCE, 100000, 4));
        // The mock login gives the player the abilities of the level's game mode; NPCs never target invulnerable ones.
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        h.assertFalse(EntityCustomNpc.isUntargetablePlayer(player), "precondition: the NPCs may target the player");
        return player;
    }

    private static void hit(GameTestHelper h, EntityCustomNpc npc, ServerPlayer player, float damage) {
        h.assertTrue(npc.hurtServer(h.getLevel(), npc.damageSources().playerAttack(player), damage), "the player hits");
    }

    /** True when {@code entity} carries {@code npc}'s spawner data (its UUID as owner). */
    private static boolean spawnedBy(Entity entity, EntityCustomNpc npc) {
        return entity.getPersistentData().read("NpcSpawnerOwner", net.minecraft.core.UUIDUtil.CODEC)
                .filter(npc.getUUID()::equals).isPresent();
    }

    /** The living entities of {@code type} near {@code npc} that it spawned. */
    private static <T extends Entity> List<T> helpers(GameTestHelper h, EntityCustomNpc npc, Class<T> type) {
        return h.getLevel().getEntitiesOfClass(type, npc.getBoundingBox().inflate(16.0d),
                entity -> entity.isAlive() && spawnedBy(entity, npc));
    }

    private static String helperName(Entity entity) {
        return entity instanceof EntityCustomNpc helper ? helper.display.getName() : entity.getType().toString();
    }

    private static void spawnerSpawnsHelperWhenAttacked(GameTestHelper h) {
        spawnerClone(h, "GtSpawnHelp");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:3000L, SettingWhenAlive:{SpawnType:0, Offset:[I;2,0,2],"
                + " DespawnOnTargetLost:1b, DataEntitys:[" + cloneEntry("GtSpawnHelp") + "]}");
        var player = attacker(h, "GtSpawnP1", 3, 0);
        long start = h.getTick();
        long[] firstSeen = {-1L};
        hit(h, npc, player, 1.0f);
        h.succeedWhen(() -> {
            var helpers = helpers(h, npc, EntityCustomNpc.class);
            h.assertTrue(!helpers.isEmpty(), "a helper spawned");
            if (firstSeen[0] < 0) {
                firstSeen[0] = h.getTick();
            }
            h.assertTrue(firstSeen[0] - start <= 60, "a helper within 60 ticks: " + (firstSeen[0] - start));
            var helper = helpers.get(0);
            h.assertValueEqual("GtSpawnHelp", helper.display.getName(), "the clone");
            h.assertTrue(helper.getTarget() == player, "the helper targets the attacker: " + helper.getTarget());
            h.assertValueEqual(4, helper.stats.getSpawnCycle(), "SpawnCycle 4");
            h.assertValueEqual(0, helper.stats.getRespawnTime(), "RespawnTime 0");
            h.assertFalse(helper.ai.isReturnToStart(), "ReturnToStart false");
            h.assertValueEqual(0, helper.ai.getOnAttack(), "OnAttack 0");
            CompoundTag data = helper.getPersistentData();
            h.assertValueEqual(spawnerJob(npc).id(), data.getStringOr("NpcSpawnerId", ""), "NpcSpawnerId");
            h.assertValueEqual(0, data.getIntOr("NpcSpawnerSlot", -1), "NpcSpawnerSlot");
            h.assertFalse(data.getBooleanOr("NpcSpawnerDead", true), "NpcSpawnerDead");
            h.assertTrue(spawnerJob(npc).spawned(false).contains(helper), "tracked by the spawner");
            h.assertTrue(helper.distanceTo(npc) < 8.0f, "near the spawner: " + helper.distanceTo(npc));
            NpcStoryGameTests.removePlayer(h, player);
            helpers.forEach(Entity::discard);
            deleteClones(h, "GtSpawnHelp");
        });
    }

    /**
     * Review Focus 3: a helper killed at once is not replaced before the cooldown (wall-clock millis, x0.9..1.1) runs
     * out. The GameTest server ticks as fast as it can, so the wait is measured in millis, not ticks.
     */
    private static void spawnerRespectsCooldown(GameTestHelper h) {
        spawnerClone(h, "GtSpawnCool");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:4000L, SettingWhenAlive:{SpawnType:0,"
                + " DespawnOnTargetLost:1b, DataEntitys:[" + cloneEntry("GtSpawnCool") + "]}");
        var player = attacker(h, "GtSpawnP2", 3, 0);
        hit(h, npc, player, 1.0f);
        Entity[] first = {null};
        long[] firstSeenAt = {0L};
        boolean[] cooldownAtSpawn = {false};
        h.startSequence()
                .thenWaitUntil(() -> {
                    var helpers = helpers(h, npc, EntityCustomNpc.class);
                    h.assertTrue(!helpers.isEmpty(), "the first helper");
                    // Recorded once, in the tick the helper is seen (no retry until a 20-tick refresh sets it).
                    first[0] = helpers.get(0);
                    firstSeenAt[0] = System.currentTimeMillis();
                    cooldownAtSpawn[0] = spawnerJob(npc).isOnCooldown();
                    first[0].kill(h.getLevel()); // at once, in the tick it is seen
                })
                .thenExecute(() -> h.assertTrue(cooldownAtSpawn[0], "the turn itself started the cooldown"))
                .thenExecuteFor(40, () -> h.assertTrue(helpers(h, npc, EntityCustomNpc.class).isEmpty(),
                        "no new helper within 40 ticks"))
                .thenWaitUntil(() -> {
                    h.assertTrue(!helpers(h, npc, EntityCustomNpc.class).isEmpty(), "a new helper after the cooldown");
                    long waited = System.currentTimeMillis() - firstSeenAt[0];
                    // The cooldown started when the first helper spawned: at least 0.9 x 4000 ms, less a margin.
                    h.assertTrue(waited >= 3400L, "the new helper waited for the cooldown: " + waited + " ms");
                })
                .thenExecute(() -> {
                    h.assertValueEqual(1, helpers(h, npc, EntityCustomNpc.class).size(), "one helper per turn");
                    NpcStoryGameTests.removePlayer(h, player);
                    helpers(h, npc, EntityCustomNpc.class).forEach(Entity::discard);
                    deleteClones(h, "GtSpawnCool");
                })
                .thenSucceed();
    }

    /**
     * A target beyond the aggro range (but within SettingDistance) takes no turn: no cooldown, no cycle step; once it
     * comes within range the first entry spawns at once.
     */
    private static void spawnerWaitsForTargetInAggroRange(GameTestHelper h) {
        spawnerClone(h, "GtSpawnNear");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:4000L, SettingWhenAlive:{SpawnType:0, DespawnOnTargetLost:1b,"
                + " DataEntitys:[" + cloneEntry("GtSpawnNear") + "]}");
        npc.stats.setAggroRange(4);
        npc.ai.setOnAttack(3); // the spawner does not walk up to the player
        var job = spawnerJob(npc);
        var player = attacker(h, "GtSpawnP10", 10, 0);
        hit(h, npc, player, 1.0f);
        h.startSequence()
                .thenExecuteFor(10, () -> {
                    h.assertTrue(npc.distanceTo(player) > 4.0f, "precondition: the player is beyond the aggro range");
                    h.assertTrue(helpers(h, npc, EntityCustomNpc.class).isEmpty(), "nothing spawns out of range");
                    h.assertFalse(job.isOnCooldown(), "no turn taken, so no cooldown");
                    h.assertValueEqual(0, job.nextSlot(false), "the cycle does not move");
                })
                .thenIdle(15) // past the NPC's hurt window, so the second hit gets through
                .thenExecute(() -> {
                    player.snapTo(npc.position().add(2.0d, 0.0d, 0.0d));
                    hit(h, npc, player, 1.0f);
                })
                // The hit knocks the spawner back: the player keeps beside it.
                .thenExecuteFor(20, () -> player.snapTo(npc.position().add(2.0d, 0.0d, 0.0d)))
                .thenExecute(() -> {
                    var helpers = helpers(h, npc, EntityCustomNpc.class);
                    h.assertValueEqual(1, helpers.size(), "the first helper spawns at once in range");
                    h.assertValueEqual(0, helpers.get(0).getPersistentData().getIntOr("NpcSpawnerSlot", -1), "slot 0");
                    NpcStoryGameTests.removePlayer(h, player);
                    helpers.forEach(Entity::discard);
                    deleteClones(h, "GtSpawnNear");
                })
                .thenSucceed();
    }

    /** Fixed 1.12.2 off-by-one: one-by-one goes A, B, C and back to A, with no empty turn after C. */
    private static void spawnerOneByOneCycles(GameTestHelper h) {
        String[] names = {"GtSpawnCycA", "GtSpawnCycB", "GtSpawnCycC"};
        for (String name : names) {
            spawnerClone(h, name);
        }
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:0L, SettingWhenAlive:{SpawnType:0, DespawnOnTargetLost:1b,"
                + " DataEntitys:[" + cloneEntry(names[0]) + ", " + cloneEntry(names[1]) + ", " + cloneEntry(names[2]) + "]}");
        var job = spawnerJob(npc);
        var player = attacker(h, "GtSpawnP3", 3, 0);
        hit(h, npc, player, 1.0f);
        List<String> order = new ArrayList<>();
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        int[] nextAfterC = {-1};
        h.succeedWhen(() -> {
            for (Entity entity : List.copyOf(job.spawned(false))) {
                if (entity.isAlive() && seen.add(entity.getUUID())) {
                    order.add(helperName(entity));
                    if (order.size() == 3) {
                        nextAfterC[0] = job.nextSlot(false);
                    }
                    if (order.size() < 4) {
                        entity.kill(h.getLevel());
                    }
                }
            }
            h.assertTrue(order.size() >= 4, "four turns: " + order);
            h.assertValueEqual(List.of(names[0], names[1], names[2], names[0]), order.subList(0, 4), "the cycle");
            h.assertValueEqual(0, nextAfterC[0], "after the last entry the next turn is the first");
            NpcStoryGameTests.removePlayer(h, player);
            helpers(h, npc, EntityCustomNpc.class).forEach(Entity::discard);
            deleteClones(h, names);
        });
    }

    private static void spawnerAllSpawnsEveryEntry(GameTestHelper h) {
        spawnerClone(h, "GtSpawnAllA");
        spawnerClone(h, "GtSpawnAllB");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:3000L, SettingWhenAlive:{SpawnType:1, DespawnOnTargetLost:1b,"
                + " DataEntitys:[" + cloneEntry("GtSpawnAllA") + ", " + cloneEntry("GtSpawnAllB") + "]}");
        var player = attacker(h, "GtSpawnP4", 3, 0);
        hit(h, npc, player, 1.0f);
        h.succeedWhen(() -> {
            var names = spawnerJob(npc).spawned(false).stream().map(NpcJobGameTests::helperName).toList();
            h.assertTrue(names.contains("GtSpawnAllA") && names.contains("GtSpawnAllB"), "every entry spawned: " + names);
            for (var helper : helpers(h, npc, EntityCustomNpc.class)) {
                h.assertTrue(helper.getTarget() == player, "each targets the attacker");
            }
            NpcStoryGameTests.removePlayer(h, player);
            helpers(h, npc, EntityCustomNpc.class).forEach(Entity::discard);
            deleteClones(h, "GtSpawnAllA", "GtSpawnAllB");
        });
    }

    private static void spawnerDeadSetOnDeath(GameTestHelper h) {
        spawnerClone(h, "GtSpawnDead");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:3000L, SettingWhenDead:{SpawnType:0, DespawnOnTargetLost:1b,"
                + " DataEntitys:[" + cloneEntry("GtSpawnDead") + "]}");
        var player = attacker(h, "GtSpawnP5", 3, 0);
        h.assertTrue(helpers(h, npc, EntityCustomNpc.class).isEmpty(), "nothing before the death");
        hit(h, npc, player, 1000.0f);
        h.succeedWhen(() -> {
            h.assertTrue(npc.isKilled(), "the spawner is killed");
            var helpers = helpers(h, npc, EntityCustomNpc.class);
            h.assertTrue(!helpers.isEmpty(), "the dead set spawned");
            var helper = helpers.get(0);
            h.assertValueEqual("GtSpawnDead", helper.display.getName(), "the dead-set clone");
            h.assertTrue(helper.getPersistentData().getBooleanOr("NpcSpawnerDead", false), "marked dead set");
            h.assertTrue(helper.getTarget() == player, "targets the killer: " + helper.getTarget());
            NpcStoryGameTests.removePlayer(h, player);
            helpers.forEach(Entity::discard);
            deleteClones(h, "GtSpawnDead");
        });
    }

    private static void spawnerDespawnsHelperWithoutTarget(GameTestHelper h) {
        spawnerClone(h, "GtSpawnLost");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:3000L, SettingWhenAlive:{SpawnType:0, DespawnOnTargetLost:1b,"
                + " DataEntitys:[" + cloneEntry("GtSpawnLost") + "]}");
        var player = attacker(h, "GtSpawnP6", 3, 0);
        hit(h, npc, player, 1.0f);
        Entity[] helper = {null};
        h.startSequence()
                .thenWaitUntil(() -> {
                    var helpers = helpers(h, npc, EntityCustomNpc.class);
                    h.assertTrue(!helpers.isEmpty(), "a helper");
                    helper[0] = helpers.get(0);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertFalse(helper[0].isRemoved(), "kept while the target is there");
                    NpcStoryGameTests.removePlayer(h, player);
                })
                .thenWaitUntil(() -> {
                    h.assertTrue(helper[0].isRemoved(), "the helper is removed when its target is gone");
                    h.assertFalse(spawnerJob(npc).spawned(false).contains(helper[0]), "no longer tracked");
                })
                .thenExecute(() -> deleteClones(h, "GtSpawnLost"))
                .thenSucceed();
    }

    /** Review Focus 3: a reloaded spawner tracks its living helper and spawns no second one. */
    private static void spawnerAdoptsLivingHelpersAfterReload(GameTestHelper h) {
        spawnerClone(h, "GtSpawnKeep");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:3000L, SettingWhenAlive:{SpawnType:0, DespawnOnTargetLost:1b,"
                + " DataEntitys:[" + cloneEntry("GtSpawnKeep") + "]}");
        var player = attacker(h, "GtSpawnP7", 3, 0);
        hit(h, npc, player, 1.0f);
        Entity[] helper = {null};
        EntityCustomNpc[] copy = {null};
        h.startSequence()
                .thenWaitUntil(() -> {
                    var helpers = helpers(h, npc, EntityCustomNpc.class);
                    h.assertTrue(!helpers.isEmpty(), "a helper");
                    helper[0] = helpers.get(0);
                })
                .thenExecute(() -> {
                    CompoundTag saved = NpcGameTests.saveNpc(h, npc);
                    npc.discard();
                    copy[0] = NpcGameTests.loadNpc(h, saved);
                    h.assertTrue(h.getLevel().addFreshEntity(copy[0]), "the reloaded spawner is added");
                    h.assertValueEqual(npc.getUUID(), copy[0].getUUID(), "same spawner");
                })
                .thenExecuteFor(60, () -> {
                    h.assertTrue(helper[0].isAlive(), "the living helper is kept");
                    h.assertValueEqual(1, helpers(h, copy[0], EntityCustomNpc.class).size(), "no second helper");
                })
                .thenExecute(() -> {
                    h.assertTrue(spawnerJob(copy[0]).spawned(false).contains(helper[0]), "the reloaded spawner tracks it");
                    NpcStoryGameTests.removePlayer(h, player);
                    helpers(h, copy[0], EntityCustomNpc.class).forEach(Entity::discard);
                    deleteClones(h, "GtSpawnKeep");
                })
                .thenSucceed();
    }

    /** I-2: helpers whose chunks load after the spawner's first AI ticks are adopted before a turn spawns. */
    private static void spawnerAdoptsHelpersThatLoadLate(GameTestHelper h) {
        spawnerClone(h, "GtSpawnLate");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:3000L, SettingWhenAlive:{SpawnType:0, DespawnOnTargetLost:0b,"
                + " DataEntitys:[" + cloneEntry("GtSpawnLate") + "]}");
        var player = attacker(h, "GtSpawnP9", 3, 0);
        hit(h, npc, player, 1.0f);
        Entity[] helper = {null};
        CompoundTag[] savedHelper = {null};
        EntityCustomNpc[] copy = {null};
        EntityCustomNpc[] lateHelper = {null};
        h.startSequence()
                .thenWaitUntil(() -> {
                    var helpers = helpers(h, npc, EntityCustomNpc.class);
                    h.assertTrue(!helpers.isEmpty(), "a helper");
                    helper[0] = helpers.get(0);
                })
                .thenExecute(() -> {
                    CompoundTag saved = NpcGameTests.saveNpc(h, npc);
                    savedHelper[0] = NpcGameTests.saveNpc(h, (EntityCustomNpc) helper[0]);
                    npc.discard();
                    helper[0].discard();
                    copy[0] = NpcGameTests.loadNpc(h, saved);
                    h.assertTrue(h.getLevel().addFreshEntity(copy[0]), "the reloaded spawner is added");
                    // out of aggro range, so no turn spawns before the helper loads
                    player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(300, 300)));
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    lateHelper[0] = NpcGameTests.loadNpc(h, savedHelper[0]);
                    h.assertTrue(h.getLevel().addFreshEntity(lateHelper[0]), "the helper loads late");
                    player.snapTo(h.absoluteVec(NpcCombatGameTests.offset(3, 0)));
                    hit(h, copy[0], player, 1.0f);
                })
                .thenExecuteFor(60, () -> {
                    h.assertTrue(lateHelper[0].isAlive(), "the late helper is kept");
                    h.assertValueEqual(1, helpers(h, copy[0], EntityCustomNpc.class).size(), "no second helper");
                })
                .thenExecute(() -> {
                    h.assertTrue(spawnerJob(copy[0]).spawned(false).contains(lateHelper[0]), "the late helper is tracked");
                    NpcStoryGameTests.removePlayer(h, player);
                    helpers(h, copy[0], EntityCustomNpc.class).forEach(Entity::discard);
                    deleteClones(h, "GtSpawnLate");
                })
                .thenSucceed();
    }

    /** A 1.12.2 entity entry (marked {@code DataVersion} 1343 by the clone upgrade) is upgraded when it spawns. */
    private static void spawnerEntityEntryUpgradesLegacy(GameTestHelper h) {
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:3000L, SettingWhenAlive:{SpawnType:0, DespawnOnTargetLost:1b,"
                + " DataEntitys:[{id:\"minecraft:zombie\", DataVersion:1343, Health:20.0f, CustomName:\"GtSpawnZombie\","
                + " HandItems:[{id:\"minecraft:red_flower\", Count:1b, Damage:0s}, {}]}]}");
        var player = attacker(h, "GtSpawnP8", 3, 0);
        hit(h, npc, player, 1.0f);
        h.succeedWhen(() -> {
            var zombies = helpers(h, npc, net.minecraft.world.entity.monster.zombie.Zombie.class);
            h.assertTrue(!zombies.isEmpty(), "a zombie spawned from the 1.12.2 entry");
            h.assertTrue(spawnerJob(npc).spawned(false).contains(zombies.get(0)), "tracked");
            h.assertTrue(zombies.get(0).getTarget() == player, "targets the attacker");
            h.assertTrue(zombies.get(0).getMainHandItem().is(Items.POPPY),
                    "the 1.12.2 HandItems red_flower is upgraded to a poppy: " + zombies.get(0).getMainHandItem());
            NpcStoryGameTests.removePlayer(h, player);
            zombies.forEach(Entity::discard);
        });
    }

    /** Peaceful environment: an NPC entry spawns, a monster entry does not. */
    private static void spawnerSkipsMonstersInPeaceful(GameTestHelper h) {
        spawnerClone(h, "GtSpawnCalm");
        var npc = spawner(h, 0, 0, "SpawnerCooldownSetting:60000L, SettingWhenAlive:{SpawnType:0, DespawnOnTargetLost:1b,"
                + " DataEntitys:[" + cloneEntry("GtSpawnCalm") + ", {id:\"minecraft:zombie\"}]}");
        var player = attacker(h, "GtSpawnP9", 3, 0);
        hit(h, npc, player, 1.0f);
        var job = spawnerJob(npc);
        var monsters = job.spawnEntity(1, false);
        h.assertTrue(monsters.isEmpty(), "no zombie in peaceful: " + monsters);
        var npcs = job.spawnEntity(0, false);
        h.assertValueEqual(1, npcs.size(), "the NPC entry spawns in peaceful");
        h.assertTrue(npcs.get(0) instanceof EntityCustomNpc, "an NPC: " + npcs.get(0));
        h.assertTrue(job.spawned(false).stream().noneMatch(e -> e instanceof net.minecraft.world.entity.monster.Monster),
                "no monster tracked");
        NpcStoryGameTests.removePlayer(h, player);
        job.spawned(false).forEach(Entity::discard);
        deleteClones(h, "GtSpawnCalm");
        h.succeed();
    }

    // ---- exit ----

    /**
     * Stage exit (spec goal 16): one arena, one survival player, every job at work. Each job sits in its own corner,
     * the player at the middle (the healer and both item givers reach it, the others are gated by their own NPCs).
     */
    private static void exitJobsStory(GameTestHelper h) {
        String category = "GtExitQuest";
        List<String> messages = new ArrayList<>();
        var quests = NpcStoryGameTests.quests(h);
        var cloneStore = CloneStore.of(h.getLevel().getServer());
        List<Entity> created = new ArrayList<>();
        ServerPlayer[] playerRef = {null};
        boolean[] cleaned = {false};
        Runnable cleanup = () -> {
            if (cleaned[0]) {
                return;
            }
            cleaned[0] = true;
            List<Runnable> steps = new ArrayList<>();
            steps.add(() -> quests.deleteCategory(category));
            steps.add(() -> cloneStore.delete(9, "GtExitGiverClone"));
            steps.add(() -> deleteClones(h, "GtExitHelper"));
            for (Entity entity : created) {
                steps.add(entity::discard);
            }
            steps.add(() -> {
                if (playerRef[0] != null) {
                    NpcStoryGameTests.removePlayer(h, playerRef[0]);
                }
            });
            for (Runnable step : steps) {
                try {
                    step.run();
                } catch (RuntimeException e) {
                    // keep cleaning up
                }
            }
        };
        try {
            h.runAfterDelay(NpcCombatGameTests.MAX_TICKS - 5, cleanup);
            // guard kills the listed zombie
            var guard = guard(h, -12, -12, "GuardTargets:[{Line:\"entity.Zombie.name\"}]");
            created.add(guard);
            var zombie = still(h.spawn(EntityType.ZOMBIE, NpcCombatGameTests.offset(-7, -12)));
            created.add(zombie);
            // healer
            created.add(healer(h, 5, 0, heal(10, 6, 20, 0, false, true, false)));
            // conversation ends by starting the quest
            var talkA = speaker(h, "GtExitA", -8, -6);
            created.add(talkA);
            created.add(speaker(h, "GtExitB", -4, -6));
            var quest = quests.save(category, NpcStoryGameTests.newQuest("GtExitQ", EnumQuestCompletion.Instant,
                    NpcStoryGameTests.objective(EnumQuestTask.MANUAL, "GtExitQ", 1)));
            conversation(h, talkA, line(0, "hello", "GtExitA", 0) + "," + line(1, "hi", "GtExitB", 10),
                    ", ConversationQuest:" + quest.id);
            // item giver, once, gives all
            created.add(giver(h, "GtExitGiver", 2, 0, 900201, 1, 1, 600,
                    giverItem(0, "apple", 2) + "," + giverItem(1, "stick", 3), ""));
            // the 1.12.2 clone of an item giver
            var dir = h.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("customnpcs/clones/9");
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.writeString(dir.resolve("GtExitGiverClone.json"), fixture("item_giver_clone.txt"));
            var run = NpcCommandGameTests.run(h, NpcCombatGameTests.offset(-2, 0), "noppes clone spawn GtExitGiverClone 9");
            h.assertValueEqual(1, run.result(), "spawn: " + run.error());
            var cloned = h.getLevel().getEntitiesOfClass(EntityCustomNpc.class,
                    new AABB(h.absoluteVec(NpcCombatGameTests.offset(-2, 0)), h.absoluteVec(NpcCombatGameTests.offset(-2, 0))).inflate(2.0d, 3.0d, 2.0d),
                    n -> "GtGiverClone".equals(n.display.getName()));
            created.addAll(cloned);
            h.assertTrue(cloned.size() == 1, "the clone spawned: " + cloned);
            cloned.get(0).display.setName("GtExitGiverClone");
            // spawner with a clone helper
            spawnerClone(h, "GtExitHelper");
            var spawner = spawner(h, 0, 4, "SpawnerCooldownSetting:3000L, SettingWhenAlive:{SpawnType:0, Offset:[I;2,0,2],"
                    + " DespawnOnTargetLost:1b, DataEntitys:[" + cloneEntry("GtExitHelper") + "]}");
            created.add(spawner);
            // farmer
            var farmer = farmer(h, 10, 10, 1);
            created.add(farmer);
            var crop = at(12, 10);
            var chest = at(8, 10);
            wheat(h, crop, 7);
            h.setBlock(chest, Blocks.CHEST);
            ((noppes.npcs.roles.JobFarmer) farmer.job()).scanNow();
            // follower
            var leader = leader(h, -4, 12, "GtExitLead");
            created.add(leader);
            var follower = follower(h, -12, 12, "GtExitLead", 16);
            created.add(follower);

            ServerPlayer p = visitor(h, "GtExitJobs", 0, 0, messages);
            playerRef[0] = p;
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.RESISTANCE, 100000, 4));
            p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            h.assertFalse(EntityCustomNpc.isUntargetablePlayer(p), "precondition: the NPCs may target the player");
            hit(h, spawner, p, 1.0f);
            h.startSequence()
                    .thenWaitUntil(() -> {
                        h.assertFalse(zombie.isAlive(), "the guard kills the zombie");
                        h.assertTrue(p.hasEffect(MobEffects.REGENERATION), "the healer gives regeneration");
                        h.assertTrue(p.getData(NpcAttachments.QUEST_DATA).active().containsKey(quest.id),
                                "the conversation starts the quest");
                        h.assertValueEqual(2L, count(p, Items.APPLE), "the item giver's apples");
                        h.assertValueEqual(3L, count(p, Items.STICK), "the item giver's sticks");
                        var helpers = helpers(h, spawner, EntityCustomNpc.class);
                        created.addAll(helpers);
                        h.assertTrue(!helpers.isEmpty() && helpers.get(0).getTarget() == p,
                                "the spawner's helper targets the player: " + helpers);
                        h.assertTrue(inChest(h, chest, Items.WHEAT) >= 1, "the farmer stores wheat in the chest");
                        h.assertTrue(leaderOf(follower) == leader && follower.distanceTo(leader) < 5.0f,
                                "the follower walks to its leader: " + follower.distanceTo(leader));
                        h.assertValueEqual(1L, count(p, Items.SPRUCE_LOG), "the 1.12.2 clone gives a spruce log");
                    })
                    .thenExecute(() -> p.snapTo(h.absoluteVec(NpcCombatGameTests.offset(0, -12))))
                    .thenIdle(25)
                    .thenExecute(() -> p.snapTo(h.absoluteVec(NpcCombatGameTests.offset(0, 0))))
                    .thenIdle(40)
                    .thenExecute(() -> {
                        try {
                            h.assertValueEqual(2L, count(p, Items.APPLE), "the second visit gives nothing");
                            h.assertValueEqual(3L, count(p, Items.STICK), "the second visit gives nothing more");
                            h.assertValueEqual(1L, saidBy(messages, "GtExitGiver"), "said once: " + messages);
                        } finally {
                            cleanup.run();
                        }
                    })
                    .thenSucceed();
        } catch (IOException e) {
            cleanup.run();
            throw new AssertionError(e);
        } catch (RuntimeException | Error e) {
            cleanup.run();
            throw e;
        }
    }
}
