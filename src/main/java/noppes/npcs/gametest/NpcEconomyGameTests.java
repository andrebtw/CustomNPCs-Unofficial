package noppes.npcs.gametest;

import java.util.function.Consumer;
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
    }

    private NpcEconomyGameTests() {}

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
