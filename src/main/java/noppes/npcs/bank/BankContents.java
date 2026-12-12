package noppes.npcs.bank;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * What a bank holds for one owner (1.12.2 {@code BankData.getNBT}): {@code {id, cells:[{ceil, slots, NpcMiscInv}]}}.
 * Reads the older {@code ceils} key. Every cell and item stays, including those of cells the bank no longer defines
 * (ruling 7); items are raw 1.12.2 compounds until a stack is needed.
 */
public final class BankContents {

    private final CompoundTag tag;
    private final ListTag cells;

    public BankContents(int bankId) {
        tag = new CompoundTag();
        tag.putInt("id", bankId);
        cells = new ListTag();
    }

    public BankContents(CompoundTag in) {
        tag = in.copy();
        ListTag list = tag.getListOrEmpty("cells");
        if (list.isEmpty()) { list = tag.getListOrEmpty("ceils"); }
        tag.remove("ceils");
        tag.remove("cells");
        cells = list;
    }

    public int bankId() {
        return tag.getIntOr("id", -1);
    }

    /** The slot count of a cell; 0 means locked. */
    public int slots(int cell) {
        CompoundTag entry = find(cell);
        return entry == null ? 0 : entry.getIntOr("slots", 0);
    }

    public void setSlots(int cell, int slots) {
        CompoundTag entry = find(cell);
        if (entry == null) {
            entry = new CompoundTag();
            entry.putInt("ceil", cell);
            entry.put("NpcMiscInv", new ListTag());
            cells.add(entry);
        }
        entry.putInt("slots", slots);
    }

    /** The live item list of a cell, created empty when the cell is unknown. */
    public ListTag items(int cell) {
        CompoundTag entry = find(cell);
        if (entry == null) {
            setSlots(cell, 0);
            entry = find(cell);
        }
        ListTag items = entry.getList("NpcMiscInv").orElse(null);
        if (items == null) {
            items = new ListTag();
            entry.put("NpcMiscInv", items);
        }
        return items;
    }

    /** True when no cell holds an item. */
    public boolean isEmpty() {
        for (Tag t : cells) {
            if (t instanceof CompoundTag entry && !entry.getListOrEmpty("NpcMiscInv").isEmpty()) { return false; }
        }
        return true;
    }

    public CompoundTag save() {
        CompoundTag out = tag.copy();
        out.put("cells", cells.copy());
        return out;
    }

    private CompoundTag find(int cell) {
        for (Tag t : cells) {
            if (t instanceof CompoundTag entry && entry.getIntOr("ceil", 0) == cell) { return entry; }
        }
        return null;
    }
}
