package noppes.npcs.roles.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.Test;

class PlayerItemGiverDataTest {

    private static PlayerItemGiverData decode(CompoundTag root) {
        return PlayerItemGiverData.CODEC.decode(NbtOps.INSTANCE, NbtOps.INSTANCE.getMap(root).getOrThrow()).getOrThrow();
    }

    private static CompoundTag encode(PlayerItemGiverData data) {
        return (CompoundTag) PlayerItemGiverData.CODEC.encode(data, NbtOps.INSTANCE, NbtOps.INSTANCE.mapBuilder())
                .build(new CompoundTag()).getOrThrow();
    }

    private static CompoundTag entry(int id, String key, long value) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Slot", id);
        if (key.equals("Long")) {
            tag.putLong(key, value);
        } else {
            tag.putInt(key, (int) value);
        }
        return tag;
    }

    @Test
    void reads_and_writes_the_1122_keys_and_the_imported_marks() {
        CompoundTag root = new CompoundTag();
        ListTag times = new ListTag();
        times.add(entry(5, "Long", 1500000000000L));
        times.add(entry(7, "Long", 17000L));
        root.put("ItemGiversList", times);
        ListTag chained = new ListTag();
        chained.add(entry(6, "Integer", 2));
        root.put("ItemGiverChained", chained);
        // 9 has no time: its mark is dropped
        root.put("ItemGiversImported", new IntArrayTag(new int[] {5, 9}));

        PlayerItemGiverData data = decode(root);
        assertEquals(1500000000000L, data.time(5).orElseThrow());
        assertEquals(17000L, data.time(7).orElseThrow());
        assertTrue(data.time(8).isEmpty());
        assertEquals(2, data.index(6));
        assertEquals(0, data.index(5));
        assertTrue(data.isImported(5));
        assertFalse(data.isImported(7));
        assertFalse(data.isImported(9));

        CompoundTag out = encode(data);
        assertEquals(times, out.getListOrEmpty("ItemGiversList"));
        assertEquals(chained, out.getListOrEmpty("ItemGiverChained"));
        assertEquals(new IntArrayTag(new int[] {5}), out.get("ItemGiversImported"));
    }

    @Test
    void a_gift_time_clears_the_imported_mark() {
        PlayerItemGiverData data = new PlayerItemGiverData();
        data.setImportedTime(3, 42L);
        assertTrue(data.isImported(3));
        data.setTime(3, 10L);
        assertFalse(data.isImported(3));
        assertEquals(10L, data.time(3).orElseThrow());
        assertTrue(decode(new CompoundTag()).time(3).isEmpty());
    }
}
