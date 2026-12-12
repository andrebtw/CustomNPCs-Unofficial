package noppes.npcs.bank;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * A bank definition (1.12.2 {@code Bank}). Keeps every compound key it does not interpret. {@link #load} reads the
 * three forms 1.12.2 wrote (the original {@code StartSlots} form, {@code BankCeils}, {@code BankCells}); {@link #save}
 * always writes the current one.
 */
public final class Bank {

    private static final String[] ORIGINAL_KEYS = {"StartSlots", "MaxSlots", "BankCurrency", "BankUpgrade"};

    /** Everything except the cells and the access list. */
    private final CompoundTag tag;
    private final List<CellSettings> cells = new ArrayList<>();
    private final List<String> access = new ArrayList<>();

    private Bank(CompoundTag tag) {
        this.tag = tag;
    }

    public int id() {
        return tag.getIntOr("BankID", -1);
    }

    void setId(int id) {
        tag.putInt("BankID", id);
    }

    public String name() {
        return tag.getStringOr("Username", "");
    }

    void setName(String name) {
        tag.putString("Username", name);
    }

    public boolean isPublic() {
        return tag.getBooleanOr("IsPublic", false);
    }

    public boolean isWhiteList() {
        return tag.getBooleanOr("IsWhiteList", false);
    }

    public boolean isChanging() {
        return tag.getBooleanOr("IsChanging", true);
    }

    public String owner() {
        return tag.getStringOr("Owner", "");
    }

    public List<String> access() {
        return Collections.unmodifiableList(access);
    }

    public List<CellSettings> cells() {
        return Collections.unmodifiableList(cells);
    }

    /** The 1.12.2 constructor's bank: a 27 to 54 cell and a 9 to 27 cell opened with a diamond. */
    public static Bank createDefault(int id) {
        CompoundTag t = new CompoundTag();
        t.putInt("BankID", id);
        t.putString("Username", "Default Bank");
        t.putBoolean("IsPublic", false);
        t.putBoolean("IsWhiteList", false);
        t.putBoolean("IsChanging", true);
        t.putString("Owner", "");
        Bank bank = new Bank(t);
        CompoundTag c0 = cellTag(0, 27, 54);
        c0.put("CeilUpgrade", stack("minecraft:gold_ingot", 1));
        CompoundTag c1 = cellTag(1, 9, 27);
        c1.put("CeilCurrency", stack("minecraft:diamond", 1));
        c1.put("CeilUpgrade", stack("minecraft:gold_ingot", 2));
        bank.cells.add(new CellSettings(c0));
        bank.cells.add(new CellSettings(c1));
        return bank;
    }

    public static Bank load(CompoundTag in) {
        CompoundTag t = in.copy();
        Bank bank = new Bank(t);
        if (in.contains("StartSlots")) {
            t.remove("StartSlots");
            for (String key : ORIGINAL_KEYS) { t.remove(key); }
            t.putBoolean("IsPublic", false);
            t.putBoolean("IsWhiteList", false);
            t.putBoolean("IsChanging", true);
            bank.loadOriginalCells(in);
        } else {
            ListTag list = in.getListOrEmpty("BankCells");
            if (list.isEmpty()) { list = in.getListOrEmpty("BankCeils"); }
            for (Tag c : list) {
                if (c instanceof CompoundTag ct) { bank.cells.add(new CellSettings(ct)); }
            }
            for (Tag a : in.getListOrEmpty("BankNamesPlayersAccess")) {
                if (a instanceof StringTag s) { bank.access.add(s.value()); }
            }
        }
        t.remove("BankCells");
        t.remove("BankCeils");
        t.remove("BankNamesPlayersAccess");
        return bank;
    }

    /**
     * The original form: a currency and an upgrade inventory, one cell per slot. 1.12.2 sized both inventories at
     * {@code MaxSlots} and dropped later slots; a stored slot past that still gets its own cell here (ruling 7).
     */
    private void loadOriginalCells(CompoundTag in) {
        List<CompoundTag> currency = slotItems(in.getCompoundOrEmpty("BankCurrency"));
        List<CompoundTag> upgrade = slotItems(in.getCompoundOrEmpty("BankUpgrade"));
        int count = Math.max(in.getIntOr("MaxSlots", 0), Math.max(currency.size(), upgrade.size()));
        for (int i = 0; i < count; i++) {
            CompoundTag open = i < currency.size() ? currency.get(i) : new CompoundTag();
            CompoundTag up = i < upgrade.size() ? upgrade.get(i) : new CompoundTag();
            boolean hasUpgrade = !isEmptyStack(up);
            CompoundTag c = cellTag(i, 27, hasUpgrade ? 54 : 27);
            if (!isEmptyStack(open)) { c.put("CeilCurrency", open); }
            if (hasUpgrade) {
                up.putByte("Count", (byte) 1);
                c.put("CeilUpgrade", up);
            }
            cells.add(new CellSettings(c));
        }
    }

    /** The {@code NpcMiscInv} items of an inventory compound by slot, without their {@code Slot} key. */
    private static List<CompoundTag> slotItems(CompoundTag inv) {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : inv.getListOrEmpty("NpcMiscInv")) {
            if (!(t instanceof CompoundTag item)) { continue; }
            int slot = item.getByteOr("Slot", (byte) 0) & 0xFF;
            CompoundTag copy = item.copy();
            copy.remove("Slot");
            while (out.size() <= slot) { out.add(new CompoundTag()); }
            out.set(slot, copy);
        }
        return out;
    }

    private static boolean isEmptyStack(CompoundTag stack) {
        String id = stack.getStringOr("id", "");
        return id.isEmpty() || id.equals("minecraft:air") || stack.getByteOr("Count", (byte) 1) <= 0;
    }

    private static CompoundTag cellTag(int cell, int start, int max) {
        CompoundTag c = new CompoundTag();
        c.putInt("Ceil", cell);
        c.putInt("StartCeil", start);
        c.putInt("MaxCeil", max);
        c.putInt("CeilId", cell);
        c.putInt("CeilUpgradeMoney", 0);
        c.putInt("CeilUpgradeDonat", 0);
        c.putInt("CeilCurrencyMoney", 0);
        c.putInt("CeilCurrencyDonat", 0);
        c.putBoolean("Free", false);
        return c;
    }

    private static CompoundTag stack(String id, int count) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putByte("Count", (byte) count);
        t.putShort("Damage", (short) 0);
        return t;
    }

    /** The current form: {@code BankCells}, with unknown keys kept. */
    public CompoundTag save() {
        CompoundTag out = tag.copy();
        ListTag list = new ListTag();
        for (CellSettings c : cells) { list.add(c.save()); }
        out.put("BankCells", list);
        ListTag names = new ListTag();
        for (String a : access) { names.add(StringTag.valueOf(a)); }
        out.put("BankNamesPlayersAccess", names);
        return out;
    }
}
