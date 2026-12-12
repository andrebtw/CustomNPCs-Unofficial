package noppes.npcs.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class PlayerBankDataTest {

    @Test
    void bank_data_round_trips() {
        CompoundTag item = new CompoundTag();
        item.putByte("Slot", (byte) 2);
        item.putString("id", "minecraft:stick");
        item.putInt("count", 3);
        ListTag inv = new ListTag();
        inv.add(item);
        CompoundTag cell = new CompoundTag();
        cell.putInt("ceil", 1);
        cell.putInt("slots", 30);
        cell.put("NpcMiscInv", inv);
        ListTag cells = new ListTag();
        cells.add(cell);
        CompoundTag contents = new CompoundTag();
        contents.putInt("id", 5);
        contents.put("cells", cells);
        ListTag list = new ListTag();
        list.add(contents);
        CompoundTag root = new CompoundTag();
        root.put("BankData", list);

        PlayerBankData data = PlayerBankData.CODEC
                .decode(NbtOps.INSTANCE, NbtOps.INSTANCE.getMap(root).getOrThrow()).getOrThrow();
        assertFalse(data.isEmpty());
        assertEquals(30, data.get(5).slots(1));
        assertEquals(1, data.get(5).items(1).size());
        assertTrue(data.get(9).items(0).isEmpty());

        BankContents added = new BankContents(7);
        added.setSlots(0, 9);
        data.put(added);
        assertEquals(3, data.all().size());

        Tag written = PlayerBankData.CODEC.encode(data, NbtOps.INSTANCE, NbtOps.INSTANCE.mapBuilder())
                .build(new CompoundTag()).getOrThrow();
        ListTag out = ((CompoundTag) written).getListOrEmpty("BankData");
        assertEquals(3, out.size());
        assertEquals(contents, out.getCompoundOrEmpty(0));
        assertTrue(new PlayerBankData().isEmpty());
    }
}
