package noppes.npcs.gametest;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import noppes.npcs.clone.CloneText;
import noppes.npcs.util.LegacyItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.constants.EnumQuestCompletion;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.quest.Quest;

/**
 * GameTests for money, transport, banks and mail (stage 2d-4), run in the combat arena. Tests share one level and
 * one world folder: every category, quest and player tag a test creates is unique to it.
 */
public final class NpcEconomyGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("quest_pays_money_and_donat", () -> NpcEconomyGameTests::questPaysMoneyAndDonat);
        FUNCTIONS.register("fix_inventory_upgrades_and_drops", () -> NpcEconomyGameTests::fixInventoryUpgradesAndDrops);
    }

    private NpcEconomyGameTests() {}

    static final String FIXTURE = "/data/customnpcs/gametest_fixture/economy/";

    /** Writes {@code economy/<fixture>.dat.json} (CloneText) gzip-compressed to {@code target}, creating its folders. */
    static void installDat(String fixture, Path target) {
        try (InputStream in = NpcEconomyGameTests.class.getResourceAsStream(FIXTURE + fixture + ".dat.json")) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + FIXTURE + fixture + ".dat.json");
            }
            CompoundTag tag = CloneText.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            Files.createDirectories(target.getParent());
            NbtIo.writeCompressed(tag, target);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (CloneText.ParseException e) {
            throw new IllegalStateException("bad fixture " + fixture, e);
        }
    }

    private static void fixInventoryUpgradesAndDrops(GameTestHelper h) {
        CompoundTag holder = new CompoundTag();
        ListTag list = new ListTag();
        list.add(legacySlot(0, "minecraft:red_flower", 3));
        list.add(legacySlot(1, "othermod:widget", 1));
        holder.put("NpcMiscInv", list);
        holder.putInt("NpcMiscInvSize", 2);
        List<String> dropped = new ArrayList<>();
        new LegacyItems(h.getLevel().registryAccess()).fixInventory(holder, "inv", dropped);

        ListTag fixed = holder.getListOrEmpty("NpcMiscInv");
        h.assertValueEqual(1, fixed.size(), "entries kept");
        CompoundTag kept = fixed.getCompoundOrEmpty(0);
        h.assertValueEqual("minecraft:poppy", kept.getStringOr("id", "?"), "upgraded id");
        h.assertValueEqual(3, kept.getIntOr("count", 0), "count");
        h.assertTrue(dropped.stream().anyMatch(d -> d.contains("othermod:widget") && d.contains("slot 1")),
                "dropped item reported");
        h.succeed();
    }

    /** A 1.12.2 {@code nbtItemStackList} entry: {@code Slot} plus the item fields flat. */
    private static CompoundTag legacySlot(int slot, String id, int count) {
        CompoundTag entry = new CompoundTag();
        entry.putInt("Slot", slot);
        entry.putString("id", id);
        entry.putByte("Count", (byte) count);
        entry.putShort("Damage", (short) 0);
        return entry;
    }

    private static void questPaysMoneyAndDonat(GameTestHelper h) {
        String category = "GtPayMoney";
        ServerPlayer player = NpcStoryGameTests.questPlayer(h, "GtPayMoneyP");
        try {
            Quest q = NpcStoryGameTests.newQuest("GtPayMoney", EnumQuestCompletion.Instant,
                    NpcStoryGameTests.objective(EnumQuestTask.MANUAL, "GtPayMoneyTask", 1));
            q.setRewardMoney(40);
            q.setRewardDonat(3);
            q = NpcStoryGameTests.quests(h).save(category, q);
            h.assertValueEqual(PlayerQuests.StartResult.STARTED, PlayerQuests.start(player, q, false), "start");

            PlayerQuests.setProgress(player, q, q.objectives().get(0), 1);

            h.assertValueEqual(40L, PlayerMoney.of(player).coins(), "coins");
            h.assertValueEqual(3L, PlayerMoney.of(player).donat(), "donat");
            h.succeed();
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.quests(h).deleteCategory(category);
        }
    }
}
