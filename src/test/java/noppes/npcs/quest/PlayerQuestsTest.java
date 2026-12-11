package noppes.npcs.quest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import noppes.npcs.constants.EnumQuestRepeat;
import org.junit.jupiter.api.Test;

class PlayerQuestsTest {

    private static Quest quest(int id, EnumQuestRepeat repeat) {
        CompoundTag file = new CompoundTag();
        file.putInt("QuestRepeat", repeat.ordinal());
        return Quest.load(id, "Test", file);
    }

    /** Finished at game time 1000 or, for the real-time repeats, at wall-clock millis 5000. */
    private static boolean acceptable(EnumQuestRepeat repeat, long gameTime, long wallMillis) {
        PlayerQuestData data = new PlayerQuestData();
        boolean realTime = repeat == EnumQuestRepeat.RLDAILY || repeat == EnumQuestRepeat.RLWEEKLY;
        data.markFinished(1, realTime ? 5000L : 1000L);
        return PlayerQuests.canAccept(data, quest(1, repeat), gameTime, wallMillis);
    }

    @Test
    void repeat_timers() {
        assertFalse(acceptable(EnumQuestRepeat.NONE, Long.MAX_VALUE / 2, Long.MAX_VALUE / 2), "NONE never");
        assertTrue(acceptable(EnumQuestRepeat.REPEATABLE, 1000L, 5000L), "REPEATABLE always");
        assertFalse(acceptable(EnumQuestRepeat.MCDAILY, 24999L, 0L), "MCDAILY one tick early");
        assertTrue(acceptable(EnumQuestRepeat.MCDAILY, 25000L, 0L), "MCDAILY after 24000 ticks");
        assertFalse(acceptable(EnumQuestRepeat.MCWEEKLY, 168999L, 0L), "MCWEEKLY one tick early");
        assertTrue(acceptable(EnumQuestRepeat.MCWEEKLY, 169000L, 0L), "MCWEEKLY after 168000 ticks");
        assertFalse(acceptable(EnumQuestRepeat.RLDAILY, 1_000_000L, 5000L + 86_400_000L - 1), "RLDAILY one ms early");
        assertTrue(acceptable(EnumQuestRepeat.RLDAILY, 0L, 5000L + 86_400_000L), "RLDAILY after a day");
        assertFalse(acceptable(EnumQuestRepeat.RLWEEKLY, 1_000_000L, 5000L + 604_800_000L - 1), "RLWEEKLY one ms early");
        assertTrue(acceptable(EnumQuestRepeat.RLWEEKLY, 0L, 5000L + 604_800_000L), "RLWEEKLY after a week");

        PlayerQuestData fresh = new PlayerQuestData();
        assertTrue(PlayerQuests.canAccept(fresh, quest(2, EnumQuestRepeat.NONE), 0L, 0L), "never finished");
        fresh.active().put(2, new PlayerQuestData.ActiveQuest());
        assertFalse(PlayerQuests.canAccept(fresh, quest(2, EnumQuestRepeat.REPEATABLE), 0L, 0L), "active");
    }

    @Test
    void compare_items_rules() {
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        ItemStack damaged = new ItemStack(Items.IRON_SWORD);
        damaged.set(DataComponents.DAMAGE, 40);
        assertTrue(PlayerQuests.compareItems(sword, sword.copy(), false, false), "same");
        assertFalse(PlayerQuests.compareItems(sword, damaged, false, false), "damaged");
        assertTrue(PlayerQuests.compareItems(sword, damaged, true, false), "damaged, damage ignored");

        ItemStack dirt = new ItemStack(Items.DIRT, 5);
        ItemStack named = new ItemStack(Items.DIRT);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Gold"));
        assertTrue(PlayerQuests.compareItems(dirt, new ItemStack(Items.DIRT, 2), false, false), "count ignored");
        assertFalse(PlayerQuests.compareItems(dirt, named, false, false), "renamed");
        assertFalse(PlayerQuests.compareItems(dirt, named, true, false), "renamed, damage ignored");
        assertTrue(PlayerQuests.compareItems(dirt, named, false, true), "renamed, components ignored");

        ItemStack stone = new ItemStack(Items.STONE);
        for (boolean ignoreDamage : new boolean[] {false, true}) {
            for (boolean ignoreNbt : new boolean[] {false, true}) {
                assertFalse(PlayerQuests.compareItems(dirt, stone, ignoreDamage, ignoreNbt), "different items");
                assertFalse(PlayerQuests.compareItems(dirt, ItemStack.EMPTY, ignoreDamage, ignoreNbt), "empty");
            }
        }
    }
}
