package noppes.npcs.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.MapCodec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import noppes.npcs.dialog.PlayerDialogData;
import noppes.npcs.quest.PlayerQuestData.ActiveQuest;
import org.junit.jupiter.api.Test;

class PlayerQuestDataTest {

    private static <T> T roundTrip(MapCodec<T> codec, T value) {
        Tag tag = codec.codec().encodeStart(NbtOps.INSTANCE, value).getOrThrow();
        return codec.codec().parse(NbtOps.INSTANCE, tag).getOrThrow();
    }

    @Test
    void dialog_data_round_trips() {
        PlayerDialogData d = new PlayerDialogData();
        d.read(3);
        d.option(7, 1);
        d.option(7, 4);
        d.read(9);
        PlayerDialogData back = roundTrip(PlayerDialogData.CODEC, d);
        assertEquals(java.util.Set.of(3, 7, 9), back.readIds());
        assertTrue(back.has(7));
        assertTrue(back.unread(8));
        assertFalse(back.unread(3));
        CompoundTag tag = (CompoundTag) PlayerDialogData.CODEC.codec().encodeStart(NbtOps.INSTANCE, d).getOrThrow();
        assertEquals(3, tag.getListOrEmpty("DialogData").size());
        assertEquals(2, tag.getListOrEmpty("DialogData").getCompoundOrEmpty(1).getIntArray("OptionRead").orElseThrow().length);
    }

    @Test
    void quest_data_round_trips() {
        PlayerQuestData q = new PlayerQuestData();
        ActiveQuest a = new ActiveQuest();
        a.completed = true;
        a.startedAt = 123456789012L;
        a.setCount(0, "zombie", 4);
        CompoundTag item = new CompoundTag();
        item.putString("id", "minecraft:stick");
        item.putInt("count", 2);
        a.setCrafted(1, item, 5);
        a.setFound(2, "Spawn", true);
        a.extra.putString("Unknown", "kept");
        q.active().put(11, a);
        q.markFinished(20, 777L);

        PlayerQuestData back = roundTrip(PlayerQuestData.CODEC, q);
        ActiveQuest b = back.active().get(11);
        assertTrue(b.completed);
        assertEquals(123456789012L, b.startedAt);
        assertEquals(4, b.count(0));
        assertEquals(5, b.crafted(1));
        assertEquals(item, b.extra.getListOrEmpty("Crafts").getCompoundOrEmpty(0).getCompoundOrEmpty("Item"));
        assertTrue(b.found(2));
        assertFalse(b.found(0));
        assertEquals("kept", b.extra.getStringOr("Unknown", ""));
        assertTrue(back.isFinished(20));
        assertEquals(777L, back.finishedAt(20).getAsLong());
        assertFalse(back.isFinished(11));

        CompoundTag tag = (CompoundTag) PlayerQuestData.CODEC.codec().encodeStart(NbtOps.INSTANCE, q).getOrThrow();
        CompoundTag inner = tag.getCompoundOrEmpty("QuestData");
        assertEquals(11, inner.getListOrEmpty("ActiveQuests").getCompoundOrEmpty(0).getIntOr("Quest", 0));
        assertEquals(777L, inner.getListOrEmpty("CompletedQuests").getCompoundOrEmpty(0).getLongOr("Date", 0));
    }

    @Test
    void counts_by_objective_index() {
        ActiveQuest a = new ActiveQuest();
        a.setCount(0, "zombie", 2);
        a.setCount(2, "creeper", 5);
        assertEquals(2, a.count(0));
        assertEquals(0, a.count(1));
        assertEquals(5, a.count(2));
        a.setCount(1, "skeleton", 3);
        assertEquals(3, a.count(1));
        assertEquals(3, a.extra.getListOrEmpty("Targets").size());
        a.setCount(0, "zombie", 9);
        assertEquals(9, a.count(0));
        assertEquals(3, a.extra.getListOrEmpty("Targets").size());
    }

    @Test
    void finished_quests_can_be_removed_and_cleared() {
        PlayerQuestData q = new PlayerQuestData();
        q.markFinished(1, 5L);
        assertTrue(q.removeFinished(1));
        assertFalse(q.removeFinished(1));
        assertTrue(q.finishedAt(1).isEmpty());
        q.markFinished(2, 5L);
        q.active().put(3, new ActiveQuest());
        q.clear();
        assertFalse(q.isFinished(2));
        assertTrue(q.active().isEmpty());
    }

    @Test
    void empty_data_decodes_without_lists() {
        CompoundTag tag = new CompoundTag();
        tag.put("QuestData", new CompoundTag());
        PlayerQuestData q = PlayerQuestData.CODEC.codec().parse(NbtOps.INSTANCE, tag).getOrThrow();
        assertTrue(q.active().isEmpty());
    }
}
