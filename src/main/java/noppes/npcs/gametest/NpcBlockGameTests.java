package noppes.npcs.gametest;

import java.util.function.Consumer;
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

    static {
        NOON.register("availability_daytime_by_day", () -> NpcBlockGameTests::availabilityDaytimeByDay);
        MIDNIGHT.register("availability_daytime_by_night", () -> NpcBlockGameTests::availabilityDaytimeByNight);
        FUNCTIONS.register("availability_dialog_and_quest", () -> NpcBlockGameTests::availabilityDialogAndQuest);
        FUNCTIONS.register("availability_faction_stance", () -> NpcBlockGameTests::availabilityFactionStance);
        FUNCTIONS.register("availability_scoreboard", () -> NpcBlockGameTests::availabilityScoreboard);
        FUNCTIONS.register("availability_money_and_items", () -> NpcBlockGameTests::availabilityMoneyAndItems);
        FUNCTIONS.register("availability_names_health_gm_level",
                () -> NpcBlockGameTests::availabilityNamesHealthGmLevel);
        FUNCTIONS.register("availability_unported_families", () -> NpcBlockGameTests::availabilityUnportedFamilies);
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
            h.assertValueEqual(12, Availability.hourOf(h.getLevel().getDayTime()), "hour at noon");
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
            h.assertValueEqual(0, Availability.hourOf(h.getLevel().getDayTime()), "hour at midnight");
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
}
