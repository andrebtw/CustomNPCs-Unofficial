package noppes.npcs.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import noppes.npcs.blocks.BlockBorder;
import noppes.npcs.blocks.BlockNpcRedstone;
import noppes.npcs.blocks.tiles.TileBorder;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import noppes.npcs.blocks.tiles.TileRedstoneBlock;
import noppes.npcs.blocks.tiles.TileWaypoint;
import noppes.npcs.quest.PlayerQuestData;
import noppes.npcs.registry.NpcBlocks;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.availability.Availability;
import noppes.npcs.constants.EnumQuestCompletion;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.quest.Quest;
import noppes.npcs.registry.NpcAttachments;

/** GameTests for availability and the border and redstone blocks (stage 2d-5), run in the combat arena. */
public final class NpcBlockGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** The day time is level-wide: these two run in the arena at noon (hour 12) and at midnight (hour 0). */
    static final DeferredRegister<Consumer<GameTestHelper>> NOON =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);
    static final DeferredRegister<Consumer<GameTestHelper>> MIDNIGHT =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** The redstone block turns off while NPCs are frozen: it runs in the freeze environment, alone. */
    static final DeferredRegister<Consumer<GameTestHelper>> FROZEN =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FROZEN.register("redstone_off_when_npcs_frozen", () -> NpcBlockGameTests::redstoneOffWhenFrozen);
        FUNCTIONS.register("redstone_turns_on_near_and_off_away", () -> NpcBlockGameTests::redstoneOnNearOffAway);
        FUNCTIONS.register("redstone_powers_through_a_block", () -> NpcBlockGameTests::redstonePowersThroughABlock);
        FUNCTIONS.register("redstone_removal_updates_blocks_behind", () -> NpcBlockGameTests::redstoneRemovalUpdatesBehind);
        FUNCTIONS.register("redstone_neighbour_data_is_its_own_key", () -> NpcBlockGameTests::redstoneNeoForgeDataIsOwnKey);
        FUNCTIONS.register("redstone_hysteresis", () -> NpcBlockGameTests::redstoneHysteresis);
        FUNCTIONS.register("redstone_detailed_ranges", () -> NpcBlockGameTests::redstoneDetailedRanges);
        FUNCTIONS.register("redstone_availability_gates", () -> NpcBlockGameTests::redstoneAvailabilityGates);
        FUNCTIONS.register("redstone_data_round_trips", () -> NpcBlockGameTests::redstoneDataRoundTrips);
        NOON.register("availability_daytime_by_day", () -> NpcBlockGameTests::availabilityDaytimeByDay);
        MIDNIGHT.register("availability_daytime_by_night", () -> NpcBlockGameTests::availabilityDaytimeByNight);
        FUNCTIONS.register("availability_dialog_and_quest", () -> NpcBlockGameTests::availabilityDialogAndQuest);
        FUNCTIONS.register("availability_faction_stance", () -> NpcBlockGameTests::availabilityFactionStance);
        FUNCTIONS.register("availability_scoreboard", () -> NpcBlockGameTests::availabilityScoreboard);
        FUNCTIONS.register("availability_money_and_items", () -> NpcBlockGameTests::availabilityMoneyAndItems);
        FUNCTIONS.register("availability_names_health_gm_level",
                () -> NpcBlockGameTests::availabilityNamesHealthGmLevel);
        FUNCTIONS.register("availability_unported_families", () -> NpcBlockGameTests::availabilityUnportedFamilies);
        FUNCTIONS.register("waypoint_completes_location_objective", () -> NpcBlockGameTests::waypointCompletes);
        FUNCTIONS.register("waypoint_out_of_range_or_other_name", () -> NpcBlockGameTests::waypointOutOfRangeOrOtherName);
        FUNCTIONS.register("waypoint_respects_step_order", () -> NpcBlockGameTests::waypointRespectsStepOrder);
        FUNCTIONS.register("waypoint_marks_once", () -> NpcBlockGameTests::waypointMarksOnce);
        FUNCTIONS.register("waypoint_range_floor_and_unnamed", () -> NpcBlockGameTests::waypointRangeFloorAndUnnamed);
        FUNCTIONS.register("waypoint_data_round_trips", () -> NpcBlockGameTests::waypointDataRoundTrips);
        FUNCTIONS.register("border_turns_back_failing_player", () -> NpcBlockGameTests::borderTurnsBackFailingPlayer);
        FUNCTIONS.register("border_lets_qualifying_player_pass", () -> NpcBlockGameTests::borderLetsQualifyingPass);
        FUNCTIONS.register("border_spares_creative", () -> NpcBlockGameTests::borderSparesCreative);
        FUNCTIONS.register("border_survives_explosion", () -> NpcBlockGameTests::borderSurvivesExplosion);
        FUNCTIONS.register("border_climbs_to_air", () -> NpcBlockGameTests::borderClimbsToAir);
        FUNCTIONS.register("border_discards_pushed_players_pearl", () -> NpcBlockGameTests::borderDiscardsPearl);
        FUNCTIONS.register("border_dismounts_riding_player", () -> NpcBlockGameTests::borderDismountsRidingPlayer);
        FUNCTIONS.register("border_pearl_of_owner_in_other_level_is_only_discarded",
                () -> NpcBlockGameTests::borderPearlOwnerInOtherLevel);
        FUNCTIONS.register("border_copies_adjacent_settings", () -> NpcBlockGameTests::borderCopiesAdjacent);
        FUNCTIONS.register("border_adjacent_search_prefers_faces", () -> NpcBlockGameTests::borderPrefersFaces);
        FUNCTIONS.register("border_rotation_from_data", () -> NpcBlockGameTests::borderRotationFromData);
        // Loads a 1.12.2 quest into the shared registry: the story reload environment runs it alone.
        NpcStoryGameTests.RELOAD.register("exit_waypoint_border_story", () -> NpcBlockGameTests::exitWaypointBorderStory);
        FUNCTIONS.register("border_data_round_trips", () -> NpcBlockGameTests::borderDataRoundTrips);
    }

    private NpcBlockGameTests() {}

    // ---- availability fixtures ----

    private static CompoundTag entry(Object... kv) {
        CompoundTag c = new CompoundTag();
        for (int i = 0; i < kv.length; i += 2) {
            String k = (String) kv[i];
            if (kv[i + 1] instanceof Integer n) {
                c.putInt(k, n);
            } else {
                c.putString(k, (String) kv[i + 1]);
            }
        }
        return c;
    }

    private static CompoundTag holder(String listKey, CompoundTag... entries) {
        ListTag list = new ListTag();
        for (CompoundTag e : entries) {
            list.add(e);
        }
        CompoundTag c = new CompoundTag();
        c.put(listKey, list);
        return c;
    }

    private static boolean available(CompoundTag holder, ServerPlayer player) {
        return Availability.load(holder).isAvailable(player);
    }

    private static CompoundTag daytime(int from, int to) {
        CompoundTag c = new CompoundTag();
        c.putIntArray("AvailabilityDayTime", new int[] {from, to});
        return c;
    }

    // ---- day time ----

    private static void availabilityDaytimeByDay(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtAvailDayP");
        try {
            int hour = Availability.hourOf(h.getLevel().getDayTime());
            h.assertTrue(hour >= 11 && hour <= 13, "hour near noon (the batch clock drifts): " + hour);
            h.assertTrue(available(daytime(6, 18), player), "[6,18] at noon");
            h.assertFalse(available(daytime(18, 6), player), "[18,6] at noon");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    private static void availabilityDaytimeByNight(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtAvailNightP");
        try {
            int hour = Availability.hourOf(h.getLevel().getDayTime());
            h.assertTrue(hour >= 23 || hour <= 1, "hour near midnight (the batch clock drifts): " + hour);
            h.assertFalse(available(daytime(6, 18), player), "[6,18] at midnight");
            h.assertTrue(available(daytime(18, 6), player), "[18,6] at midnight");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    // ---- dialogs and quests ----

    private static void availabilityDialogAndQuest(GameTestHelper h) {
        String category = "GtAvail";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtAvailDqP");
        try {
            CompoundTag dialogAfter = holder("AvailabilityDialogs", entry("ID", 90001, "Availability", 1));
            CompoundTag dialogBefore = holder("AvailabilityDialogs", entry("ID", 90001, "Availability", 2));
            h.assertFalse(available(dialogAfter, player), "After before reading");
            h.assertTrue(available(dialogBefore, player), "Before before reading");
            player.getData(NpcAttachments.DIALOG_DATA).read(90001);
            h.assertTrue(available(dialogAfter, player), "After once read");
            h.assertFalse(available(dialogBefore, player), "Before once read");

            Quest q = NpcStoryGameTests.quests(h).save(category, NpcStoryGameTests.newQuest("GtAvailQuest",
                    EnumQuestCompletion.Npc, NpcStoryGameTests.objective(EnumQuestTask.MANUAL, "GtAvailTask", 1)));
            CompoundTag after = holder("AvailabilityQuests", entry("ID", q.id, "Availability", 1));
            CompoundTag before = holder("AvailabilityQuests", entry("ID", q.id, "Availability", 2));
            CompoundTag active = holder("AvailabilityQuests", entry("ID", q.id, "Availability", 3));
            CompoundTag notActive = holder("AvailabilityQuests", entry("ID", q.id, "Availability", 4));
            CompoundTag completed = holder("AvailabilityQuests", entry("ID", q.id, "Availability", 5));
            CompoundTag canStart = holder("AvailabilityQuests", entry("ID", q.id, "Availability", 6));

            h.assertTrue(available(before, player), "Before: not finished");
            h.assertTrue(available(notActive, player), "NotActive: not started");
            h.assertTrue(available(canStart, player), "CanStart: not started");
            h.assertFalse(available(after, player), "After: not finished");
            h.assertFalse(available(active, player), "Active: not started");
            h.assertFalse(available(completed, player), "Completed: not started");

            PlayerQuests.start(player, q, false);
            h.assertTrue(available(active, player), "Active: started");
            h.assertFalse(available(notActive, player), "NotActive: started");
            h.assertFalse(available(canStart, player), "CanStart: already active");
            h.assertFalse(available(completed, player), "Completed: objective open");
            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);
            h.assertTrue(available(completed, player), "Completed: objective done, quest still active");
            h.assertFalse(available(after, player), "After: not turned in");

            PlayerQuests.finish(player, q, false);
            h.assertTrue(available(after, player), "After: finished");
            h.assertFalse(available(before, player), "Before: finished");
            h.assertFalse(available(active, player), "Active: finished");
            h.assertTrue(available(notActive, player), "NotActive: finished");
            h.assertFalse(available(completed, player), "Completed: finished quests are not active");
            h.assertFalse(available(canStart, player), "CanStart: a one-shot quest is not repeatable");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.quests(h).deleteCategory(category);
        }
    }

    // ---- faction ----

    private static void availabilityFactionStance(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtAvailFacP");
        try {
            var faction = noppes.npcs.faction.FactionRegistry.get(h.getLevel().getServer()).get(1);
            h.assertTrue(faction != null, "faction 1 exists");
            player.getData(NpcAttachments.FACTION_POINTS).set(1, faction.neutralPoints - 1);
            CompoundTag isHostile = holder("AvailabilityFactions", entry("ID", 1, "Stance", 2, "Availability", 1));
            CompoundTag isNotHostile = holder("AvailabilityFactions", entry("ID", 1, "Stance", 2, "Availability", 2));
            CompoundTag isNeutral = holder("AvailabilityFactions", entry("ID", 1, "Stance", 1, "Availability", 1));
            h.assertTrue(available(isHostile, player), "Is Hostile under neutral");
            h.assertFalse(available(isNotHostile, player), "Is Not Hostile under neutral");
            h.assertFalse(available(isNeutral, player), "Is Neutral under neutral");

            player.getData(NpcAttachments.FACTION_POINTS).set(1, faction.neutralPoints);
            h.assertTrue(available(isNeutral, player), "Is Neutral at neutral");
            h.assertFalse(available(isHostile, player), "Is Hostile at neutral");
            player.getData(NpcAttachments.FACTION_POINTS).set(1, faction.friendlyPoints);
            h.assertTrue(available(isNotHostile, player), "Is Not Hostile at friendly");

            CompoundTag missing = holder("AvailabilityFactions", entry("ID", 987654, "Stance", 2, "Availability", 1));
            h.assertTrue(available(missing, player), "a missing faction does not restrict");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    // ---- scoreboard ----

    private static void availabilityScoreboard(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtAvailScoreP");
        var scoreboard = h.getLevel().getServer().getScoreboard();
        Objective objective = scoreboard.getObjective("gtavail");
        if (objective != null) {
            scoreboard.removeObjective(objective);
        }
        objective = scoreboard.addObjective("gtavail", ObjectiveCriteria.DUMMY, Component.literal("gtavail"),
                ObjectiveCriteria.RenderType.INTEGER, true, null);
        try {
            CompoundTag bigger4 = holder("AvailabilityScoreboards",
                    entry("Objective", "gtavail", "Availability", 2, "Value", 4));
            CompoundTag equal6 = holder("AvailabilityScoreboards",
                    entry("Objective", "gtavail", "Availability", 1, "Value", 6));
            CompoundTag smaller6 = holder("AvailabilityScoreboards",
                    entry("Objective", "gtavail", "Availability", 0, "Value", 6));
            h.assertFalse(available(bigger4, player), "no score fails");
            h.assertTrue(scoreboard.getPlayerScoreInfo(player, objective) == null, "checking did not create a score");

            scoreboard.getOrCreatePlayerScore(player, objective).set(5);
            h.assertTrue(available(bigger4, player), "5 > 4");
            h.assertFalse(available(equal6, player), "5 == 6");
            h.assertTrue(available(smaller6, player), "5 < 6");
            CompoundTag equal5 = holder("AvailabilityScoreboards",
                    entry("Objective", "gtavail", "Availability", 1, "Value", 5));
            h.assertTrue(available(equal5, player), "5 == 5");
            CompoundTag unknown = holder("AvailabilityScoreboards",
                    entry("Objective", "gtavail_missing", "Availability", 2, "Value", 0));
            h.assertFalse(available(unknown, player), "an unknown objective fails");
            h.succeed();
        } finally {
            scoreboard.removeObjective(objective);
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    // ---- money and items ----

    private static CompoundTag itemSlot(GameTestHelper h, int slot, ItemStack stack) {
        CompoundTag tag = (CompoundTag) net.minecraft.world.item.ItemStack.CODEC
                .encodeStart(h.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), stack)
                .getOrThrow();
        tag.putInt("Slot", slot);
        return tag;
    }

    private static void availabilityMoneyAndItems(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtAvailMoneyP");
        try {
            PlayerMoney.of(player).setCoins(10);
            CompoundTag smaller20 = holder("AvailabilityMoneys", entry("Type", 0, "EqualsType", 0, "Value", 20));
            CompoundTag bigger20 = holder("AvailabilityMoneys", entry("Type", 0, "EqualsType", 2, "Value", 20));
            CompoundTag donat = holder("AvailabilityMoneys", entry("Type", 1, "EqualsType", 2, "Value", 5));
            h.assertTrue(available(smaller20, player), "10 coins SMALLER 20");
            h.assertFalse(available(bigger20, player), "10 coins BIGGER 20");
            h.assertFalse(available(donat, player), "no donations BIGGER 5");
            PlayerMoney.of(player).setDonat(9);
            h.assertTrue(available(donat, player), "9 donations BIGGER 5");

            player.getInventory().clearContent();
            CompoundTag contains = holder("AvailabilityMiscInv", entry("type", 1));
            contains.put("NpcMiscInv", itemList(itemSlot(h, 0, new ItemStack(Items.DIAMOND))));
            CompoundTag except = holder("AvailabilityMiscInv", entry("type", 2));
            except.put("NpcMiscInv", itemList(itemSlot(h, 0, new ItemStack(Items.DIAMOND))));
            h.assertFalse(available(contains, player), "Contains without the diamond");
            h.assertTrue(available(except, player), "Except without the diamond");
            player.getInventory().add(new ItemStack(Items.DIAMOND, 3));
            h.assertTrue(available(contains, player), "Contains with the diamond");
            h.assertFalse(available(except, player), "Except with the diamond");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    private static ListTag itemList(CompoundTag... items) {
        ListTag list = new ListTag();
        for (CompoundTag item : items) {
            list.add(item);
        }
        return list;
    }

    // ---- names, health, creative only, level ----

    private static void availabilityNamesHealthGmLevel(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtAvailNameP", "GtAvailNameP");
        try {
            CompoundTag onlyOther = holder("AvailabilityPlayerNames", entry("Name", "GtSomeoneElse", "Availability", 0));
            CompoundTag onlyMe = holder("AvailabilityPlayerNames", entry("Name", "GtAvailNameP", "Availability", 0));
            CompoundTag exceptMe = holder("AvailabilityPlayerNames", entry("Name", "GtAvailNameP", "Availability", 1));
            CompoundTag exceptOther = holder("AvailabilityPlayerNames", entry("Name", "GtSomeoneElse", "Availability", 1));
            h.assertFalse(available(onlyOther, player), "Only another name");
            h.assertTrue(available(onlyMe, player), "Only my name");
            h.assertFalse(available(exceptMe, player), "Except my name (the 1.12.2 root-key bug read this as Only)");
            h.assertTrue(available(exceptOther, player), "Except another name");

            player.setHealth(player.getMaxHealth() / 2.0f);
            CompoundTag above60 = new CompoundTag();
            above60.putInt("AvailabilityHealth", 60);
            above60.putInt("AvailabilityHealthType", 1);
            CompoundTag below60 = new CompoundTag();
            below60.putInt("AvailabilityHealth", 60);
            below60.putInt("AvailabilityHealthType", 2);
            h.assertFalse(available(above60, player), "50 % needs more than 60");
            h.assertTrue(available(below60, player), "50 % is under 60");

            CompoundTag gm = new CompoundTag();
            gm.putBoolean("OnlyGM", true);
            h.assertFalse(available(gm, player), "OnlyGM in survival");

            CompoundTag level3 = new CompoundTag();
            level3.putInt("AvailabilityMinPlayerLevel", 3);
            player.experienceLevel = 2;
            h.assertFalse(available(level3, player), "level 2 of 3");
            player.experienceLevel = 3;
            h.assertTrue(available(level3, player), "level 3 of 3");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    // ---- families without a system behind them ----

    private static void availabilityUnportedFamilies(GameTestHelper h) {
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtAvailUnportedP");
        try {
            CompoundTag inSide = holder("AvailabilityRegions", entry("ID", 1, "Availability", 1));
            CompoundTag outSide = holder("AvailabilityRegions", entry("ID", 1, "Availability", 2));
            h.assertFalse(available(inSide, player), "InSide a region");
            h.assertTrue(available(outSide, player), "OutSide a region");

            CompoundTag only = holder("AvailabilityStoredData", entry("Key", "k", "Value", "", "Type", 0));
            CompoundTag except = holder("AvailabilityStoredData", entry("Key", "k", "Value", "", "Type", 1));
            CompoundTag bigger = holder("AvailabilityStoredData", entry("Key", "k", "Value", "1", "Type", 4));
            h.assertFalse(available(only, player), "stored data ONLY on an empty store");
            h.assertTrue(available(except, player), "stored data EXCEPT on an empty store");
            h.assertFalse(available(bigger, player), "stored data BIGGER on an empty store");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
    }

    // ---- waypoint ----

    private static final String LOCATION_LINE = "quest.message.location.1";

    /** Places a waypoint at the arena centre (relative 16,1,16) and loads {@code data} into it. */
    private static TileWaypoint waypoint(GameTestHelper h, String name, Integer range, String extra) {
        BlockPos pos = new BlockPos(16, 1, 16);
        h.setBlock(pos, NpcBlocks.WAYPOINT.get());
        TileWaypoint tile = (TileWaypoint) h.getBlockEntity(pos, TileWaypoint.class);
        CompoundTag data = new CompoundTag();
        if (name != null) {
            data.putString("LocationName", name);
        }
        if (range != null) {
            data.putInt("LocationRange", range);
        }
        if (extra != null) {
            CompoundTag stored = new CompoundTag();
            stored.putString("Key", extra);
            data.put("CustomNPCsData", stored);
        }
        tile.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(), data));
        return tile;
    }

    /** A survival player {@code distance} blocks south of the waypoint, counting the system messages it receives. */
    private static ServerPlayer waypointPlayer(GameTestHelper h, String name, double distance, List<Component> messages) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name, messages::add);
        player.snapTo(h.absoluteVec(new Vec3(16.5d, 1.0d, 16.5d + distance)));
        return player;
    }

    private static long locationLines(List<Component> messages) {
        return messages.stream().filter(m -> m.getContents() instanceof TranslatableContents tc
                && tc.getKey().equals(LOCATION_LINE)).count();
    }

    private static boolean found(ServerPlayer player, Quest q, int index) {
        return PlayerQuests.progress(player, q, q.objectives().get(index)) >= 1;
    }

    private static void waypointCompletes(GameTestHelper h) {
        String category = "GtWayA";
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = waypointPlayer(h, "GtWayAP", 2.0d, messages);
        try {
            Quest q = NpcStoryGameTests.quests(h).save(category, NpcStoryGameTests.newQuest("GtWayAQuest",
                    EnumQuestCompletion.Instant, NpcStoryGameTests.objective(EnumQuestTask.LOCATION, "GtWayA", 1)));
            q.setShowProgressInChat(true);
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");
            waypoint(h, "GtWayA", 3, null);
            h.runAfterDelay(25, () -> {
                try {
                    PlayerQuestData data = player.getData(NpcAttachments.QUEST_DATA);
                    h.assertTrue(data.isFinished(q.id), "the Instant quest was turned in");
                    h.assertFalse(data.active().containsKey(q.id), "no longer active");
                    h.assertValueEqual(1L, locationLines(messages), "location lines");
                    h.succeed();
                } finally {
                    NpcStoryGameTests.removePlayer(h, player);
                    NpcStoryGameTests.quests(h).deleteCategory(category);
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.quests(h).deleteCategory(category);
            throw e;
        }
    }

    private static void waypointOutOfRangeOrOtherName(GameTestHelper h) {
        String category = "GtWayB";
        List<Component> messages = new ArrayList<>();
        ServerPlayer far = waypointPlayer(h, "GtWayBFar", 6.0d, messages);
        ServerPlayer near = waypointPlayer(h, "GtWayBNear", 2.0d, messages);
        try {
            Quest q = NpcStoryGameTests.quests(h).save(category, NpcStoryGameTests.newQuest("GtWayBQuest",
                    EnumQuestCompletion.Npc, NpcStoryGameTests.objective(EnumQuestTask.LOCATION, "GtWayB", 1)));
            PlayerQuests.start(far, q, false);
            PlayerQuests.start(near, q, false);
            waypoint(h, "GtWayBOther", 3, null);
            h.runAfterDelay(30, () -> {
                try {
                    h.assertFalse(found(near, q, 0), "another waypoint name does not match");
                    h.assertFalse(found(far, q, 0), "out of range and another name");
                    waypoint(h, "GtWayB", 3, null);
                    h.runAfterDelay(30, () -> {
                        try {
                            h.assertTrue(found(near, q, 0), "the right name within range is found");
                            h.assertFalse(found(far, q, 0), "6 blocks away is outside a range of 3");
                            h.succeed();
                        } finally {
                            NpcStoryGameTests.removePlayer(h, near);
                            NpcStoryGameTests.removePlayer(h, far);
                            NpcStoryGameTests.quests(h).deleteCategory(category);
                        }
                    });
                } catch (RuntimeException e) {
                    NpcStoryGameTests.removePlayer(h, near);
                    NpcStoryGameTests.removePlayer(h, far);
                    NpcStoryGameTests.quests(h).deleteCategory(category);
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, near);
            NpcStoryGameTests.removePlayer(h, far);
            NpcStoryGameTests.quests(h).deleteCategory(category);
            throw e;
        }
    }

    private static void waypointRespectsStepOrder(GameTestHelper h) {
        String category = "GtWayC";
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = waypointPlayer(h, "GtWayCP", 2.0d, messages);
        try {
            Quest q = NpcStoryGameTests.newQuest("GtWayCQuest", EnumQuestCompletion.Npc,
                    NpcStoryGameTests.objective(EnumQuestTask.MANUAL, "GtWayCTask", 1),
                    NpcStoryGameTests.objective(EnumQuestTask.LOCATION, "GtWayC", 1));
            q.setStep(1);
            q = NpcStoryGameTests.quests(h).save(category, q);
            Quest quest = q;
            PlayerQuests.start(player, quest, false);
            waypoint(h, "GtWayC", 3, null);
            h.runAfterDelay(25, () -> {
                try {
                    h.assertFalse(found(player, quest, 1), "not found while the manual objective is open");
                    PlayerQuests.setProgress(player, quest, quest.objectives().get(0), 1);
                    h.runAfterDelay(25, () -> {
                        try {
                            h.assertTrue(found(player, quest, 1), "found once the manual objective is done");
                            h.succeed();
                        } finally {
                            NpcStoryGameTests.removePlayer(h, player);
                            NpcStoryGameTests.quests(h).deleteCategory(category);
                        }
                    });
                } catch (RuntimeException e) {
                    NpcStoryGameTests.removePlayer(h, player);
                    NpcStoryGameTests.quests(h).deleteCategory(category);
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.quests(h).deleteCategory(category);
            throw e;
        }
    }

    private static void waypointMarksOnce(GameTestHelper h) {
        String category = "GtWayD";
        List<Component> loud = new ArrayList<>();
        List<Component> quiet = new ArrayList<>();
        ServerPlayer loudPlayer = waypointPlayer(h, "GtWayDLoud", 2.0d, loud);
        ServerPlayer quietPlayer = waypointPlayer(h, "GtWayDQuiet", 1.0d, quiet);
        try {
            Quest chat = NpcStoryGameTests.newQuest("GtWayDChat", EnumQuestCompletion.Npc,
                    NpcStoryGameTests.objective(EnumQuestTask.LOCATION, "GtWayD", 1));
            chat.setShowProgressInChat(true);
            chat = NpcStoryGameTests.quests(h).save(category, chat);
            Quest silent = NpcStoryGameTests.newQuest("GtWayDSilent", EnumQuestCompletion.Npc,
                    NpcStoryGameTests.objective(EnumQuestTask.LOCATION, "GtWayD", 1));
            silent.setShowProgressInChat(false);
            silent = NpcStoryGameTests.quests(h).save(category, silent);
            Quest chatQuest = chat;
            Quest silentQuest = silent;
            PlayerQuests.start(loudPlayer, chatQuest, false);
            PlayerQuests.start(quietPlayer, silentQuest, false);
            waypoint(h, "GtWayD", 4, null);
            h.runAfterDelay(45, () -> {
                try {
                    h.assertTrue(found(loudPlayer, chatQuest, 0), "found with chat on");
                    h.assertValueEqual(1L, locationLines(loud), "one line in 45 ticks of standing there");
                    h.assertTrue(found(quietPlayer, silentQuest, 0), "found with chat off");
                    h.assertValueEqual(0L, locationLines(quiet), "no line with ShowProgressInChat off");
                    h.succeed();
                } finally {
                    NpcStoryGameTests.removePlayer(h, loudPlayer);
                    NpcStoryGameTests.removePlayer(h, quietPlayer);
                    NpcStoryGameTests.quests(h).deleteCategory(category);
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, loudPlayer);
            NpcStoryGameTests.removePlayer(h, quietPlayer);
            NpcStoryGameTests.quests(h).deleteCategory(category);
            throw e;
        }
    }

    private static void waypointRangeFloorAndUnnamed(GameTestHelper h) {
        String category = "GtWayE";
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = waypointPlayer(h, "GtWayEP", 2.0d, messages);
        try {
            Quest named = NpcStoryGameTests.quests(h).save(category, NpcStoryGameTests.newQuest("GtWayENamed",
                    EnumQuestCompletion.Npc, NpcStoryGameTests.objective(EnumQuestTask.LOCATION, "GtWayE", 1)));
            Quest unnamed = NpcStoryGameTests.quests(h).save(category, NpcStoryGameTests.newQuest("GtWayEUnnamed",
                    EnumQuestCompletion.Npc, NpcStoryGameTests.objective(EnumQuestTask.LOCATION, "", 1)));
            PlayerQuests.start(player, named, false);
            PlayerQuests.start(player, unnamed, false);
            TileWaypoint tile = waypoint(h, null, 5, null);
            h.assertValueEqual("", tile.name(), "unnamed");
            h.runAfterDelay(25, () -> {
                try {
                    h.assertFalse(found(player, unnamed, 0), "an unnamed waypoint matches no objective, not even an empty one");
                    h.assertFalse(found(player, named, 0), "an unnamed waypoint does nothing");
                    TileWaypoint floored = waypoint(h, "GtWayE", 0, null);
                    h.assertValueEqual(2, floored.range(), "LocationRange 0 reads as 2");
                    h.runAfterDelay(25, () -> {
                        try {
                            h.assertTrue(found(player, named, 0), "range 2 reaches a player 2 blocks away");
                            h.succeed();
                        } finally {
                            NpcStoryGameTests.removePlayer(h, player);
                            NpcStoryGameTests.quests(h).deleteCategory(category);
                        }
                    });
                } catch (RuntimeException e) {
                    NpcStoryGameTests.removePlayer(h, player);
                    NpcStoryGameTests.quests(h).deleteCategory(category);
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.quests(h).deleteCategory(category);
            throw e;
        }
    }

    private static void waypointDataRoundTrips(GameTestHelper h) {
        TileWaypoint tile = waypoint(h, "GtWayG", 7, "kept");
        h.assertValueEqual("GtWayG", tile.name(), "name");
        h.assertValueEqual(7, tile.range(), "range");
        CompoundTag saved = tile.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertValueEqual("GtWayG", saved.getStringOr("LocationName", ""), "saved name");
        h.assertValueEqual(7, saved.getIntOr("LocationRange", 0), "saved range");
        h.assertValueEqual("kept", saved.getCompoundOrEmpty("CustomNPCsData").getStringOr("Key", ""), "stored data key");
        tile.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(), saved));
        h.assertValueEqual("GtWayG", tile.name(), "name after reload");
        h.assertValueEqual(7, tile.range(), "range after reload");

        TileWaypoint unnamed = waypoint(h, null, null, null);
        CompoundTag empty = unnamed.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertFalse(empty.contains("LocationName"), "LocationName is written only when not empty");
        h.assertValueEqual(10, empty.getIntOr("LocationRange", 0), "default range 10");
        h.succeed();
    }

    // ---- redstone block ----

    private static final BlockPos REDSTONE_POS = new BlockPos(16, 1, 16);
    private static final BlockPos LAMP_POS = new BlockPos(17, 1, 16);

    /**
     * An NPC redstone block at the arena centre with a lamp beside it, loaded with {@code data} plus an availability
     * that admits only {@code owner} (other tests' players share the level).
     */
    private static TileRedstoneBlock redstone(GameTestHelper h, String owner, boolean active, CompoundTag data) {
        h.setBlock(LAMP_POS, Blocks.REDSTONE_LAMP);
        h.setBlock(REDSTONE_POS, NpcBlocks.REDSTONE.get().defaultBlockState().setValue(BlockNpcRedstone.ACTIVE, active));
        TileRedstoneBlock tile = (TileRedstoneBlock) h.getBlockEntity(REDSTONE_POS, TileRedstoneBlock.class);
        CompoundTag root = data == null ? new CompoundTag() : data.copy();
        ListTag names = new ListTag();
        names.add(entry("Name", owner, "Availability", 0));
        root.put("AvailabilityPlayerNames", names);
        root.putBoolean("BlockActivated", active);
        tile.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(), root));
        return tile;
    }

    private static ServerPlayer redstonePlayer(GameTestHelper h, String name, double dx, double dy, double dz) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name);
        movePlayer(h, player, dx, dy, dz);
        return player;
    }

    private static void movePlayer(GameTestHelper h, ServerPlayer player, double dx, double dy, double dz) {
        player.snapTo(h.absoluteVec(new Vec3(16.5d + dx, 1.0d + dy, 16.5d + dz)));
    }

    private static boolean powered(GameTestHelper h) {
        return h.getBlockState(REDSTONE_POS).getValue(BlockNpcRedstone.ACTIVE);
    }

    private static boolean lit(GameTestHelper h) {
        return h.getBlockState(LAMP_POS).getValue(RedstoneLampBlock.LIT);
    }

    private static void redstoneOnNearOffAway(GameTestHelper h) {
        ServerPlayer player = redstonePlayer(h, "GtRedAP", 0, 0, 5);
        try {
            redstone(h, "GtRedAP", false, null);
            h.runAfterDelay(30, () -> {
                try {
                    h.assertTrue(powered(h), "a player 5 blocks away turns it on");
                    h.assertTrue(lit(h), "the lamp beside it is lit");
                    movePlayer(h, player, 0, 0, 25);
                    h.runAfterDelay(30, () -> {
                        try {
                            h.assertFalse(powered(h), "a player 25 blocks away turns it off");
                            h.assertFalse(lit(h), "the lamp goes out");
                            h.succeed();
                        } finally {
                            NpcStoryGameTests.removePlayer(h, player);
                        }
                    });
                } catch (RuntimeException e) {
                    NpcStoryGameTests.removePlayer(h, player);
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static final BlockPos CONDUCTOR_POS = new BlockPos(17, 1, 16);
    private static final BlockPos FAR_LAMP_POS = new BlockPos(18, 1, 16);

    private static void clearBehind(GameTestHelper h) {
        h.setBlock(CONDUCTOR_POS, Blocks.AIR);
        h.setBlock(FAR_LAMP_POS, Blocks.AIR);
    }

    private static boolean farLit(GameTestHelper h) {
        return h.getBlockState(FAR_LAMP_POS).getValue(RedstoneLampBlock.LIT);
    }

    /** Strong power reaches through a solid block: stone beside the block, a lamp behind the stone. */
    private static void redstonePowersThroughABlock(GameTestHelper h) {
        ServerPlayer player = redstonePlayer(h, "GtRedFP", 0, 0, 3);
        try {
            redstone(h, "GtRedFP", false, null);
            h.setBlock(CONDUCTOR_POS, Blocks.STONE);
            h.setBlock(FAR_LAMP_POS, Blocks.REDSTONE_LAMP);
            h.runAfterDelay(30, () -> {
                try {
                    h.assertTrue(powered(h), "a player 3 blocks away turns it on");
                    h.assertTrue(farLit(h), "the lamp behind the stone is lit");
                    movePlayer(h, player, 0, 0, 25);
                    h.runAfterDelay(30, () -> {
                        try {
                            h.assertFalse(powered(h), "a player 25 blocks away turns it off");
                            h.assertFalse(farLit(h), "the lamp behind the stone goes out");
                            h.succeed();
                        } finally {
                            clearBehind(h);
                            NpcStoryGameTests.removePlayer(h, player);
                        }
                    });
                } catch (RuntimeException e) {
                    clearBehind(h);
                    NpcStoryGameTests.removePlayer(h, player);
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            clearBehind(h);
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    /** Removing a powered block lets the lamp behind the stone go out. */
    private static void redstoneRemovalUpdatesBehind(GameTestHelper h) {
        ServerPlayer player = redstonePlayer(h, "GtRedGP", 0, 0, 3);
        Runnable cleanup = () -> {
            clearBehind(h);
            NpcStoryGameTests.removePlayer(h, player);
        };
        try {
            redstone(h, "GtRedGP", true, null);
            h.setBlock(CONDUCTOR_POS, Blocks.STONE);
            h.setBlock(FAR_LAMP_POS, Blocks.REDSTONE_LAMP);
            // setBlock does not make the lamp re-check its power: nudge it from the stone (not the code under test)
            h.getLevel().updateNeighborsAt(h.absolutePos(CONDUCTOR_POS), Blocks.STONE);
            h.runAfterDelay(5, () -> {
                try {
                    h.assertTrue(powered(h), "the block is on (a player is near)");
                    h.assertTrue(farLit(h), "the lamp behind the stone is lit while the block is on");
                    h.setBlock(REDSTONE_POS, Blocks.AIR);
                    h.runAfterDelay(10, () -> {
                        try {
                            h.assertFalse(farLit(h), "the lamp goes out once the block is gone");
                            h.succeed();
                        } finally {
                            cleanup.run();
                        }
                    });
                } catch (RuntimeException e) {
                    cleanup.run();
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            cleanup.run();
            throw e;
        }
    }

    /** {@code NeoForgeData} belongs to the block entity: what changes after load is what is saved. */
    private static void redstoneNeoForgeDataIsOwnKey(GameTestHelper h) {
        CompoundTag data = new CompoundTag();
        CompoundTag neo = new CompoundTag();
        neo.putString("Old", "x");
        data.put("NeoForgeData", neo);
        TileRedstoneBlock tile = redstone(h, "GtRedHP", false, data);
        tile.getPersistentData().remove("Old");
        tile.getPersistentData().putString("New", "y");
        CompoundTag saved = tile.saveWithoutMetadata(h.getLevel().registryAccess());
        CompoundTag savedNeo = saved.getCompoundOrEmpty("NeoForgeData");
        h.assertValueEqual("y", savedNeo.getStringOr("New", ""), "a key added after load is saved");
        h.assertFalse(savedNeo.contains("Old"), "a key removed after load stays removed");
        h.succeed();
    }

    private static void redstoneHysteresis(GameTestHelper h) {
        ServerPlayer player = redstonePlayer(h, "GtRedBP", 0, 0, 15);
        try {
            redstone(h, "GtRedBP", true, null);
            h.runAfterDelay(30, () -> {
                try {
                    h.assertTrue(powered(h), "15 blocks is outside the on-range 12 but inside the off-range 20: stays on");
                    h.succeed();
                } finally {
                    NpcStoryGameTests.removePlayer(h, player);
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void redstoneDetailedRanges(GameTestHelper h) {
        ServerPlayer player = redstonePlayer(h, "GtRedCP", 0, 3, 0);
        try {
            CompoundTag data = new CompoundTag();
            data.putBoolean("BlockIsDetailed", true);
            data.putInt("BlockOnRangeX", 12);
            data.putInt("BlockOnRangeY", 1);
            data.putInt("BlockOnRangeZ", 12);
            redstone(h, "GtRedCP", false, data);
            h.runAfterDelay(30, () -> {
                try {
                    h.assertFalse(powered(h), "3 blocks above is outside an on-range of 1 vertically");
                    movePlayer(h, player, 0, 0, 3);
                    h.runAfterDelay(30, () -> {
                        try {
                            h.assertTrue(powered(h), "level with it, 3 blocks away, is inside the horizontal range");
                            h.succeed();
                        } finally {
                            NpcStoryGameTests.removePlayer(h, player);
                        }
                    });
                } catch (RuntimeException e) {
                    NpcStoryGameTests.removePlayer(h, player);
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void redstoneAvailabilityGates(GameTestHelper h) {
        ServerPlayer player = redstonePlayer(h, "GtRedDP", 0, 0, 3);
        try {
            CompoundTag data = new CompoundTag();
            data.putBoolean("OnlyGM", true);
            redstone(h, "GtRedDP", false, data);
            h.runAfterDelay(30, () -> {
                try {
                    h.assertFalse(powered(h), "OnlyGM keeps a survival player from turning it on");
                    h.succeed();
                } finally {
                    NpcStoryGameTests.removePlayer(h, player);
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void redstoneOffWhenFrozen(GameTestHelper h) {
        ServerPlayer player = redstonePlayer(h, "GtRedEP", 0, 0, 3);
        try {
            redstone(h, "GtRedEP", true, null);
            CustomNpcs.freezeNpcs = true;
            h.runAfterDelay(30, () -> {
                try {
                    h.assertFalse(powered(h), "frozen NPCs turn it off though a player stands next to it");
                    h.succeed();
                } finally {
                    CustomNpcs.freezeNpcs = false;
                    NpcStoryGameTests.removePlayer(h, player);
                }
            });
        } catch (RuntimeException e) {
            CustomNpcs.freezeNpcs = false;
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void redstoneDataRoundTrips(GameTestHelper h) {
        CompoundTag data = new CompoundTag();
        data.putInt("BlockOnRange", 7);
        data.putInt("BlockOffRange", 9);
        data.putBoolean("BlockIsDetailed", true);
        data.putInt("BlockOnRangeX", 1);
        data.putInt("BlockOnRangeY", 2);
        data.putInt("BlockOnRangeZ", 3);
        data.putInt("BlockOffRangeX", 4);
        data.putInt("BlockOffRangeY", 5);
        data.putInt("BlockOffRangeZ", 6);
        data.putInt("AvailabilityMinPlayerLevel", 4);
        data.putString("SomeUnknownKey", "kept");
        TileRedstoneBlock tile = redstone(h, "GtRedFP", false, data);
        CompoundTag saved = tile.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertValueEqual(7, saved.getIntOr("BlockOnRange", 0), "BlockOnRange");
        h.assertValueEqual(9, saved.getIntOr("BlockOffRange", 0), "BlockOffRange");
        h.assertTrue(saved.getBooleanOr("BlockIsDetailed", false), "BlockIsDetailed");
        h.assertValueEqual(3, saved.getIntOr("BlockOnRangeZ", 0), "BlockOnRangeZ");
        h.assertValueEqual(5, saved.getIntOr("BlockOffRangeY", 0), "BlockOffRangeY");
        h.assertTrue(saved.contains("BlockActivated"), "BlockActivated is written");
        h.assertValueEqual(4, saved.getIntOr("AvailabilityMinPlayerLevel", 0), "availability keys at the root");
        h.assertValueEqual("kept", saved.getStringOr("SomeUnknownKey", ""), "unknown root keys survive");
        h.assertTrue(saved.contains("AvailabilityPlayerNames"), "player names at the root");

        TileRedstoneBlock defaults = (TileRedstoneBlock) h.getBlockEntity(REDSTONE_POS, TileRedstoneBlock.class);
        defaults.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(),
                new CompoundTag()));
        CompoundTag fresh = defaults.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertValueEqual(12, fresh.getIntOr("BlockOnRange", 0), "default on-range 12");
        h.assertValueEqual(20, fresh.getIntOr("BlockOffRange", 0), "default off-range 20");
        h.assertValueEqual(12, fresh.getIntOr("BlockOnRangeX", 0), "default on-range X 12");
        h.assertValueEqual(20, fresh.getIntOr("BlockOffRangeZ", 0), "default off-range Z 20");
        h.succeed();
    }

    // ---- border block ----

    private static final BlockPos BORDER_POS = new BlockPos(16, 1, 16);

    /** A border at the arena centre with this rotation, loaded with {@code data} (null: the defaults). */
    private static TileBorder border(GameTestHelper h, int rotation, CompoundTag data) {
        h.setBlock(BORDER_POS, NpcBlocks.BORDER.get().defaultBlockState().setValue(BlockBorder.ROTATION, rotation));
        TileBorder tile = (TileBorder) h.getBlockEntity(BORDER_POS, TileBorder.class);
        loadBorder(h, tile, data);
        return tile;
    }

    private static void loadBorder(GameTestHelper h, TileBorder tile, CompoundTag data) {
        tile.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(),
                data == null ? new CompoundTag() : data));
    }

    /** Border data whose availability fails only the player of this name ("Except"). */
    private static CompoundTag borderExcept(String name) {
        CompoundTag availability = holder("AvailabilityPlayerNames", entry("Name", name, "Availability", 1));
        CompoundTag data = new CompoundTag();
        data.put("BorderAvailability", availability);
        return data;
    }

    /** A survival player standing on the border (relative y 2, the block's own column). */
    private static ServerPlayer borderPlayer(GameTestHelper h, String name, List<Component> messages) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name, messages::add);
        player.snapTo(h.absoluteVec(new Vec3(16.5d, 2.0d, 16.5d)));
        return player;
    }

    private static boolean at(GameTestHelper h, ServerPlayer player, double x, double y, double z) {
        return player.position().distanceTo(h.absoluteVec(new Vec3(x, y, z))) < 0.01d;
    }

    private static boolean turnedBack(List<Component> messages) {
        return messages.stream().anyMatch(m -> m.getContents() instanceof TranslatableContents tc
                && tc.getKey().equals("availability.areaNotAvailable"));
    }

    private static void borderTurnsBackFailingPlayer(GameTestHelper h) {
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = borderPlayer(h, "GtBordA", messages);
        try {
            CompoundTag data = new CompoundTag();
            data.put("BorderAvailability", holder("AvailabilityPlayerNames", entry("Name", "GtBordA", "Availability", 1)));
            border(h, 0, data);
            h.runAfterDelay(5, () -> {
                try {
                    h.assertTrue(at(h, player, 16.5d, 2.0d, 15.5d), "centre of the block north of the border, same height: "
                            + player.position());
                    h.assertTrue(turnedBack(messages), "the action-bar message was sent");
                    h.succeed();
                } finally {
                    NpcStoryGameTests.removePlayer(h, player);
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void borderLetsQualifyingPass(GameTestHelper h) {
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = borderPlayer(h, "GtBordB", messages);
        try {
            border(h, 0, borderExcept("GtBordNobodyElse"));
            h.runAfterDelay(10, () -> {
                try {
                    h.assertTrue(at(h, player, 16.5d, 2.0d, 16.5d), "not moved: " + player.position());
                    h.assertFalse(turnedBack(messages), "no message");
                    h.succeed();
                } finally {
                    NpcStoryGameTests.removePlayer(h, player);
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void borderSparesCreative(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.snapTo(h.absoluteVec(new Vec3(16.5d, 2.0d, 16.5d)));
        String name = player.getName().getString();
        TileBorder tile = border(h, 0, borderExcept(name));
        h.runAfterDelay(10, () -> {
            h.assertTrue(at(h, player, 16.5d, 2.0d, 16.5d), "a creative player passes: " + player.position());
            CompoundTag data = borderExcept(name);
            data.putBoolean("Bordercreative", true);
            loadBorder(h, tile, data);
            h.runAfterDelay(10, () -> {
                h.assertTrue(at(h, player, 16.5d, 2.0d, 15.5d), "with Bordercreative it is turned back: " + player.position());
                h.succeed();
            });
        });
    }

    private static void borderClimbsToAir(GameTestHelper h) {
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = borderPlayer(h, "GtBordC", messages);
        try {
            h.setBlock(new BlockPos(16, 2, 15), Blocks.STONE);
            h.setBlock(new BlockPos(16, 3, 15), Blocks.STONE);
            TileBorder tile = border(h, 0, borderExcept("GtBordC"));
            h.runAfterDelay(5, () -> {
                try {
                    h.assertTrue(at(h, player, 16.5d, 4.0d, 15.5d), "two solid blocks: lands 2 higher: " + player.position());
                    for (int y = 2; y <= 5; y++) {
                        h.setBlock(new BlockPos(16, y, 15), Blocks.STONE);
                    }
                    CompoundTag data = borderExcept("GtBordC");
                    data.putInt("BorderHeight", 2);
                    loadBorder(h, tile, data);
                    player.snapTo(h.absoluteVec(new Vec3(16.5d, 2.0d, 16.5d)));
                    h.runAfterDelay(5, () -> {
                        try {
                            h.assertTrue(at(h, player, 16.5d, 3.0d, 15.5d),
                                    "solid up to the height: the last checked block, still in front: " + player.position());
                            h.succeed();
                        } finally {
                            NpcStoryGameTests.removePlayer(h, player);
                        }
                    });
                } catch (RuntimeException e) {
                    NpcStoryGameTests.removePlayer(h, player);
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static ThrownEnderpearl pearl(GameTestHelper h, ServerPlayer owner, double x) {
        ThrownEnderpearl pearl = new ThrownEnderpearl(h.getLevel(), owner, new ItemStack(Items.ENDER_PEARL));
        pearl.setNoGravity(true);
        pearl.setDeltaMovement(Vec3.ZERO);
        pearl.setPos(h.absoluteVec(new Vec3(x, 2.5d, 16.5d)));
        h.getLevel().addFreshEntity(pearl);
        return pearl;
    }

    private static void borderDiscardsPearl(GameTestHelper h) {
        ServerPlayer failing = NpcCommandGameTests.survivalServerPlayer(h, "GtBordD1");
        ServerPlayer passing = NpcCommandGameTests.survivalServerPlayer(h, "GtBordD2");
        failing.snapTo(h.absoluteVec(new Vec3(16.5d, 1.0d, 20.5d)));
        passing.snapTo(h.absoluteVec(new Vec3(16.5d, 1.0d, 21.5d)));
        ThrownEnderpearl bad = pearl(h, failing, 16.3d);
        ThrownEnderpearl good = pearl(h, passing, 16.7d);
        try {
            border(h, 0, borderExcept("GtBordD1"));
            h.runAfterDelay(5, () -> {
                try {
                    h.assertTrue(bad.isRemoved(), "the failing player's pearl is discarded");
                    h.assertTrue(at(h, failing, 16.5d, 3.0d, 15.5d), "its thrower is moved in front: " + failing.position());
                    h.assertFalse(good.isRemoved(), "a qualifying player's pearl stays");
                    h.assertTrue(at(h, passing, 16.5d, 1.0d, 21.5d), "its thrower stays");
                    h.succeed();
                } finally {
                    good.discard();
                    NpcStoryGameTests.removePlayer(h, failing);
                    NpcStoryGameTests.removePlayer(h, passing);
                }
            });
        } catch (RuntimeException e) {
            good.discard();
            bad.discard();
            NpcStoryGameTests.removePlayer(h, failing);
            NpcStoryGameTests.removePlayer(h, passing);
            throw e;
        }
    }

    /** A survival player riding a pig in the column is dismounted and put in front of the border. */
    private static void borderDismountsRidingPlayer(GameTestHelper h) {
        ServerPlayer player = borderPlayer(h, "GtBordR", new ArrayList<>());
        var pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(16, 2, 16));
        try {
            pig.setNoAi(true);
            h.assertTrue(player.startRiding(pig, true, false), "the player rides the pig");
            border(h, 0, borderExcept("GtBordR"));
            h.runAfterDelay(5, () -> {
                try {
                    h.assertTrue(player.getVehicle() == null, "no longer riding");
                    h.assertTrue(at(h, player, 16.5d, 2.0d, 15.5d),
                            "in front of the border: " + player.position());
                    h.assertFalse(pig.isRemoved(), "the pig stays");
                    h.succeed();
                } finally {
                    pig.discard();
                    NpcStoryGameTests.removePlayer(h, player);
                }
            });
        } catch (RuntimeException e) {
            pig.discard();
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    /**
     * Ruling 15: the border is unbreakable, so TNT must not remove it either (blast resistance 3 600 000, as bedrock).
     * A stone block on the far side of the TNT goes, which proves the blast happened.
     */
    private static void borderSurvivesExplosion(GameTestHelper h) {
        border(h, 0, null);
        BlockPos tntPos = BORDER_POS.east();
        BlockPos stonePos = tntPos.east();
        h.setBlock(stonePos, net.minecraft.world.level.block.Blocks.STONE);
        Vec3 at = h.absoluteVec(Vec3.atCenterOf(tntPos));
        net.minecraft.world.entity.item.PrimedTnt tnt =
                new net.minecraft.world.entity.item.PrimedTnt(h.getLevel(), at.x, at.y, at.z, null);
        tnt.setFuse(1);
        h.getLevel().addFreshEntity(tnt);
        h.succeedWhen(() -> {
            h.assertBlock(stonePos, b -> b == net.minecraft.world.level.block.Blocks.AIR, b -> net.minecraft.network.chat.Component.literal("the blast ran"));
            h.assertBlock(BORDER_POS, b -> b == NpcBlocks.BORDER.get(), b -> net.minecraft.network.chat.Component.literal("the border remains"));
        });
    }

    /** The owner of a pearl is in another level: the pearl goes, the owner is not moved. */
    private static void borderPearlOwnerInOtherLevel(GameTestHelper h) {
        ServerPlayer owner = NpcCommandGameTests.survivalServerPlayer(h, "GtBordO");
        var home = h.getLevel();
        var nether = home.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        owner.snapTo(h.absoluteVec(new Vec3(16.5d, 1.0d, 20.5d)));
        ThrownEnderpearl pearl = pearl(h, owner, 16.5d);
        Vec3 before = owner.position();
        try {
            owner.setServerLevel(nether);
            border(h, 0, borderExcept("GtBordO"));
            h.runAfterDelay(5, () -> {
                try {
                    h.assertTrue(pearl.isRemoved(), "the pearl is discarded");
                    h.assertTrue(owner.position().equals(before), "the owner is not moved: " + owner.position());
                    h.succeed();
                } finally {
                    owner.setServerLevel(home);
                    pearl.discard();
                    NpcStoryGameTests.removePlayer(h, owner);
                }
            });
        } catch (RuntimeException e) {
            owner.setServerLevel(home);
            pearl.discard();
            NpcStoryGameTests.removePlayer(h, owner);
            throw e;
        }
    }

    private static boolean copiedLine(List<Component> messages) {
        return messages.stream().anyMatch(m -> m.getContents() instanceof TranslatableContents tc
                && tc.getKey().equals("copy.settings.adjacent.block"));
    }

    private static CompoundTag borderSaved(GameTestHelper h, BlockPos pos) {
        return ((TileBorder) h.getBlockEntity(pos, TileBorder.class)).saveWithoutMetadata(h.getLevel().registryAccess());
    }

    private static void placeBorderBy(GameTestHelper h, BlockPos pos, int rotation, ServerPlayer placer) {
        var state = NpcBlocks.BORDER.get().defaultBlockState().setValue(BlockBorder.ROTATION, rotation);
        h.setBlock(pos, state);
        NpcBlocks.BORDER.get().setPlacedBy(h.getLevel(), h.absolutePos(pos), state, placer,
                new ItemStack(NpcBlocks.BORDER_ITEM.get()));
    }

    private static void borderCopiesAdjacent(GameTestHelper h) {
        List<Component> messages = new ArrayList<>();
        ServerPlayer placer = NpcCommandGameTests.survivalServerPlayer(h, "GtBordE", messages::add);
        try {
            CompoundTag data = borderExcept("GtBordE");
            data.putInt("BorderHeight", 4);
            data.putString("BorderMessage", "gt.border.message");
            data.putBoolean("Bordercreative", true);
            border(h, 0, data);
            BlockPos beside = new BlockPos(17, 1, 16);
            placeBorderBy(h, beside, 2, placer);
            CompoundTag saved = borderSaved(h, beside);
            h.assertValueEqual(4, saved.getIntOr("BorderHeight", 0), "height copied");
            h.assertValueEqual("gt.border.message", saved.getStringOr("BorderMessage", ""), "message copied");
            h.assertTrue(saved.getBooleanOr("Bordercreative", false), "creative copied");
            h.assertTrue(saved.getCompoundOrEmpty("BorderAvailability").contains("AvailabilityPlayerNames"),
                    "availability copied");
            h.assertValueEqual(2, saved.getIntOr("BorderRotation", -1), "its own rotation");
            h.assertValueEqual(0, borderSaved(h, BORDER_POS).getIntOr("BorderRotation", -1), "the source keeps its own");
            h.assertTrue(copiedLine(messages), "the placer is told");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, placer);
        }
    }

    /** The six faces come before the ring: a face border (height 3) wins over a corner border (height 7). */
    private static void borderPrefersFaces(GameTestHelper h) {
        ServerPlayer placer = NpcCommandGameTests.survivalServerPlayer(h, "GtBordF");
        try {
            CompoundTag ring = new CompoundTag();
            ring.putInt("BorderHeight", 7);
            CompoundTag face = new CompoundTag();
            face.putInt("BorderHeight", 3);
            h.setBlock(new BlockPos(17, 1, 17), NpcBlocks.BORDER.get().defaultBlockState());
            loadBorder(h, (TileBorder) h.getBlockEntity(new BlockPos(17, 1, 17), TileBorder.class), ring);
            h.setBlock(new BlockPos(16, 2, 16), NpcBlocks.BORDER.get().defaultBlockState());
            loadBorder(h, (TileBorder) h.getBlockEntity(new BlockPos(16, 2, 16), TileBorder.class), face);
            placeBorderBy(h, BORDER_POS, 0, placer);
            h.assertValueEqual(3, borderSaved(h, BORDER_POS).getIntOr("BorderHeight", 0), "the face border is copied");

            // Without a face border the ring is searched: the corner border level with the block.
            h.setBlock(new BlockPos(16, 2, 16), Blocks.AIR);
            placeBorderBy(h, new BlockPos(5, 1, 5), 0, placer);
            h.assertValueEqual(10, borderSaved(h, new BlockPos(5, 1, 5)).getIntOr("BorderHeight", 0),
                    "no neighbour: defaults");
            placeBorderBy(h, BORDER_POS, 0, placer);
            h.assertValueEqual(7, borderSaved(h, BORDER_POS).getIntOr("BorderHeight", 0), "the ring border is copied");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, placer);
        }
    }

    private static void borderRotationFromData(GameTestHelper h) {
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = borderPlayer(h, "GtBordG", messages);
        try {
            border(h, 0, borderExcept("GtBordG"));
            BlockPos abs = h.absolutePos(BORDER_POS);
            var run = NpcCommandGameTests.run(h, h.relativeVec(Vec3.atCenterOf(abs)),
                    "data merge block " + abs.getX() + " " + abs.getY() + " " + abs.getZ() + " {BorderRotation:2}");
            h.assertTrue(run.error() == null, "data merge: " + run.error());
            h.runAfterDelay(5, () -> {
                try {
                    h.assertValueEqual(2, h.getBlockState(BORDER_POS).getValue(BlockBorder.ROTATION), "state follows the data");
                    h.assertTrue(at(h, player, 16.5d, 2.0d, 17.5d), "the push goes south: " + player.position());
                    h.succeed();
                } finally {
                    NpcStoryGameTests.removePlayer(h, player);
                }
            });
        } catch (RuntimeException e) {
            NpcStoryGameTests.removePlayer(h, player);
            throw e;
        }
    }

    private static void borderDataRoundTrips(GameTestHelper h) {
        CompoundTag data = new CompoundTag();
        data.put("BorderAvailability", holder("AvailabilityPlayerNames", entry("Name", "GtBordH", "Availability", 1)));
        data.getCompoundOrEmpty("BorderAvailability").putString("SomeUnknownKey", "kept");
        data.putInt("BorderHeight", 6);
        data.putString("BorderMessage", "");
        data.putBoolean("Bordercreative", true);
        border(h, 3, data);
        CompoundTag saved = borderSaved(h, BORDER_POS);
        h.assertValueEqual(6, saved.getIntOr("BorderHeight", 0), "BorderHeight");
        h.assertTrue(saved.contains("BorderMessage") && saved.getStringOr("BorderMessage", "x").isEmpty(),
                "an empty message stays empty");
        h.assertTrue(saved.getBooleanOr("Bordercreative", false), "Bordercreative");
        h.assertValueEqual(3, saved.getIntOr("BorderRotation", -1), "BorderRotation is the state's");
        h.assertTrue(saved.getCompoundOrEmpty("BorderAvailability").contains("AvailabilityPlayerNames"),
                "availability compound");
        h.assertValueEqual("kept", saved.getCompoundOrEmpty("BorderAvailability").getStringOr("SomeUnknownKey", ""),
                "unknown availability keys survive");

        TileBorder fresh = (TileBorder) h.getBlockEntity(BORDER_POS, TileBorder.class);
        loadBorder(h, fresh, null);
        CompoundTag defaults = fresh.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertValueEqual(10, defaults.getIntOr("BorderHeight", 0), "default height 10");
        h.assertValueEqual("availability.areaNotAvailable", defaults.getStringOr("BorderMessage", ""), "default message");
        h.assertFalse(defaults.getBooleanOr("Bordercreative", true), "default not creative");
        h.succeed();
    }

    // ---- exit test ----

    private static final int EXIT_QUEST_ID = 9101;

    /** Availability needing quest {@link #EXIT_QUEST_ID} finished (After) and admitting only {@code owner}. */
    private static CompoundTag exitAvailability(String owner) {
        CompoundTag c = holder("AvailabilityQuests", entry("ID", EXIT_QUEST_ID, "Availability", 1));
        ListTag names = new ListTag();
        names.add(entry("Name", owner, "Availability", 0));
        c.put("AvailabilityPlayerNames", names);
        return c;
    }

    private static void exitWaypointBorderStory(GameTestHelper h) {
        String category = "GtExitTownQ";
        var quests = NpcStoryGameTests.quests(h);
        List<Component> messages = new ArrayList<>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtExitP", messages::add);
        player.snapTo(h.absoluteVec(new Vec3(16.5d, 2.0d, 16.5d)));
        BlockPos waypointPos = new BlockPos(22, 1, 16);
        BlockPos redstonePos = new BlockPos(10, 1, 16);
        BlockPos lampPos = new BlockPos(9, 1, 16);
        Runnable cleanup = () -> {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(quests.root().resolve(category));
            quests.load(h.getLevel().registryAccess());
        };
        try {
            NpcStoryGameTests.copyFixture("quests/Exit Town/9101.json",
                    quests.root().resolve(category).resolve("9101.json"));
            quests.load(h.getLevel().registryAccess());
            Quest q = quests.get(EXIT_QUEST_ID);
            h.assertTrue(q != null && q.title().equals("Exit Town"), "the 1.12.2 quest file loaded");
            h.assertValueEqual(EnumQuestTask.LOCATION, q.objectives().get(0).type, "a LOCATION objective");
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");

            CompoundTag borderData = new CompoundTag();
            borderData.put("BorderAvailability", exitAvailability("GtExitP"));
            border(h, 0, borderData);
            h.setBlock(lampPos, Blocks.REDSTONE_LAMP);
            h.setBlock(redstonePos, NpcBlocks.REDSTONE.get().defaultBlockState());
            ((TileRedstoneBlock) h.getBlockEntity(redstonePos, TileRedstoneBlock.class)).loadWithComponents(
                    TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(),
                            exitAvailability("GtExitP")));
            h.setBlock(waypointPos, NpcBlocks.WAYPOINT.get());
            CompoundTag waypointData = new CompoundTag();
            waypointData.putString("LocationName", "GtExitTown");
            waypointData.putInt("LocationRange", 3);
            ((TileWaypoint) h.getBlockEntity(waypointPos, TileWaypoint.class)).loadWithComponents(
                    TagValueInput.create(ProblemReporter.DISCARDING, h.getLevel().registryAccess(), waypointData));

            h.runAfterDelay(30, () -> {
                try {
                    h.assertTrue(at(h, player, 16.5d, 2.0d, 15.5d), "turned back by the border: " + player.position());
                    h.assertTrue(turnedBack(messages), "the border said so");
                    h.assertFalse(h.getBlockState(redstonePos).getValue(BlockNpcRedstone.ACTIVE),
                            "the redstone block stays off before the quest is done");
                    h.assertFalse(player.getData(NpcAttachments.QUEST_DATA).isFinished(q.id), "quest not finished yet");
                    player.snapTo(h.absoluteVec(new Vec3(22.5d, 1.0d, 18.5d)));
                    h.runAfterDelay(30, () -> {
                        try {
                            h.assertTrue(player.getData(NpcAttachments.QUEST_DATA).isFinished(q.id),
                                    "the waypoint finished the Instant quest");
                            messages.clear();
                            player.snapTo(h.absoluteVec(new Vec3(16.5d, 2.0d, 16.5d)));
                            h.runAfterDelay(40, () -> {
                                try {
                                    h.assertTrue(at(h, player, 16.5d, 2.0d, 16.5d),
                                            "the border lets the finished player stay: " + player.position());
                                    h.assertFalse(turnedBack(messages), "no turn-back message");
                                    h.assertTrue(h.getBlockState(redstonePos).getValue(BlockNpcRedstone.ACTIVE),
                                            "the redstone block switched on");
                                    h.assertTrue(h.getBlockState(lampPos).getValue(RedstoneLampBlock.LIT), "the lamp lit");
                                    var stone = NpcItemGameTests.legacyStack(h, NpcItemGameTests.STONE_PIG,
                                            new ArrayList<>());
                                    var pig = noppes.npcs.items.ItemSoulstoneFilled.release(null, stone, h.getLevel(),
                                            h.absolutePos(new BlockPos(18, 1, 10)));
                                    try {
                                        h.assertTrue(pig instanceof net.minecraft.world.entity.animal.pig.Pig,
                                                "the 1.12.2 pig soulstone released a pig");
                                    } finally {
                                        if (pig != null) {
                                            pig.discard();
                                        }
                                    }
                                    h.succeed();
                                } finally {
                                    cleanup.run();
                                }
                            });
                        } catch (RuntimeException e) {
                            cleanup.run();
                            throw e;
                        }
                    });
                } catch (RuntimeException e) {
                    cleanup.run();
                    throw e;
                }
            });
        } catch (RuntimeException e) {
            cleanup.run();
            throw e;
        }
    }
}
