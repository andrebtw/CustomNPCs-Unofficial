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
import noppes.npcs.blocks.BlockNpcRedstone;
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
}
