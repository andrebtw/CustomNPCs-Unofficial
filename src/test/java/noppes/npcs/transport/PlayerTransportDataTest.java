package noppes.npcs.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class PlayerTransportDataTest {

    @Test
    void transport_data_round_trips() {
        ListTag list = new ListTag();
        for (int id : new int[] {7, 3}) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Transport", id);
            list.add(entry);
        }
        CompoundTag root = new CompoundTag();
        root.put("TransportData", list);

        PlayerTransportData data = PlayerTransportData.CODEC
                .decode(NbtOps.INSTANCE, NbtOps.INSTANCE.getMap(root).getOrThrow()).getOrThrow();
        assertTrue(data.has(7) && data.has(3));
        assertFalse(data.add(7));
        assertTrue(data.add(9));
        assertTrue(data.remove(3));
        assertFalse(data.remove(3));

        Tag written = PlayerTransportData.CODEC.encode(data, NbtOps.INSTANCE, NbtOps.INSTANCE.mapBuilder())
                .build(new CompoundTag()).getOrThrow();
        ListTag out = ((CompoundTag) written).getListOrEmpty("TransportData");
        assertEquals(2, out.size());
        assertEquals(7, out.getCompoundOrEmpty(0).getIntOr("Transport", -1));
        assertEquals(9, out.getCompoundOrEmpty(1).getIntOr("Transport", -1));
        assertTrue(new PlayerTransportData().isEmpty());
    }
}
