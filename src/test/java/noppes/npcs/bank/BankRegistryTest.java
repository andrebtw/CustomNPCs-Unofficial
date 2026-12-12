package noppes.npcs.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.Test;

class BankRegistryTest {

    private static CompoundTag stack(String id, int count) {
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putByte("Count", (byte) count);
        t.putShort("Damage", (short) 0);
        return t;
    }

    private static CompoundTag cell(int id, boolean fill) {
        CompoundTag c = new CompoundTag();
        c.putInt("Ceil", id);
        c.putInt("CeilId", id);
        c.putInt("StartCeil", 9 + id);
        c.putInt("MaxCeil", 36 + id);
        c.putInt("CeilCurrencyMoney", 100 + id);
        c.putInt("CeilCurrencyDonat", 5 + id);
        c.putInt("CeilUpgradeMoney", 200 + id);
        c.putInt("CeilUpgradeDonat", 7 + id);
        c.putBoolean("Free", id == 1);
        if (fill) {
            c.put("CeilCurrency", stack("minecraft:diamond", 3));
            c.put("CeilUpgrade", stack("minecraft:gold_ingot", 2));
        }
        c.putString("CellExtra", "kept" + id);
        return c;
    }

    private static CompoundTag bank(String cellsKey) {
        CompoundTag b = new CompoundTag();
        b.putInt("BankID", 4);
        b.putString("Username", "Vault");
        b.putBoolean("IsPublic", true);
        b.putBoolean("IsWhiteList", true);
        b.putBoolean("IsChanging", false);
        b.putString("Owner", "Alex");
        ListTag access = new ListTag();
        access.add(net.minecraft.nbt.StringTag.valueOf("Bo"));
        b.put("BankNamesPlayersAccess", access);
        ListTag cells = new ListTag();
        cells.add(cell(0, true));
        cells.add(cell(1, false));
        b.put(cellsKey, cells);
        b.putString("Extra", "kept");
        return b;
    }

    private static CompoundTag file(CompoundTag... banks) {
        ListTag list = new ListTag();
        for (CompoundTag b : banks) { list.add(b); }
        CompoundTag root = new CompoundTag();
        root.put("Data", list);
        return root;
    }

    private static BankRegistry load(CompoundTag tag) {
        return BankRegistry.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
    }

    private static CompoundTag encode(BankRegistry reg) {
        return (CompoundTag) BankRegistry.CODEC.encodeStart(NbtOps.INSTANCE, reg).getOrThrow();
    }

    private static void checkCells(Bank b) {
        assertEquals(4, b.id());
        assertEquals("Vault", b.name());
        assertTrue(b.isPublic());
        assertTrue(b.isWhiteList());
        assertFalse(b.isChanging());
        assertEquals("Alex", b.owner());
        assertEquals(List.of("Bo"), b.access());
        assertEquals(2, b.cells().size());
        CellSettings c0 = b.cells().get(0);
        assertEquals(9, c0.startSlots());
        assertEquals(36, c0.maxSlots());
        assertEquals(stack("minecraft:diamond", 3), c0.openItem());
        assertEquals(stack("minecraft:gold_ingot", 2), c0.upgradeItem());
        assertEquals(100, c0.openMoney());
        assertEquals(5, c0.openDonat());
        assertEquals(200, c0.upgradeMoney());
        assertEquals(7, c0.upgradeDonat());
        assertFalse(c0.free());
        CellSettings c1 = b.cells().get(1);
        assertTrue(c1.free());
        assertTrue(c1.openItem().isEmpty());
        assertTrue(c1.upgradeItem().isEmpty());
        assertEquals(10, c1.startSlots());
    }

    @Test
    void loads_current_form() {
        CompoundTag in = bank("BankCells");
        BankRegistry reg = load(file(in));
        Bank b = reg.bank(4);
        assertNotNull(b);
        checkCells(b);
        assertEquals(in, b.save());
        CompoundTag out = encode(reg);
        assertEquals(in, out.getListOrEmpty("Data").getCompoundOrEmpty(0));
        assertEquals("kept", b.save().getStringOr("Extra", ""));
    }

    @Test
    void loads_bankceils_form() {
        BankRegistry reg = load(file(bank("BankCeils")));
        Bank b = reg.bank(4);
        checkCells(b);
        CompoundTag saved = b.save();
        assertTrue(saved.contains("BankCells"));
        assertFalse(saved.contains("BankCeils"));
        assertEquals(bank("BankCells"), saved);
    }

    @Test
    void loads_original_form() {
        CompoundTag old = new CompoundTag();
        old.putInt("BankID", 3);
        old.putString("Username", "Old");
        old.putInt("StartSlots", 1);
        old.putInt("MaxSlots", 2);
        CompoundTag emerald = stack("minecraft:emerald", 1);
        emerald.putByte("Slot", (byte) 0);
        CompoundTag gold = stack("minecraft:gold_ingot", 4);
        gold.putByte("Slot", (byte) 0);
        old.put("BankCurrency", inv(emerald));
        old.put("BankUpgrade", inv(gold));
        Bank b = load(file(old)).bank(3);
        assertNotNull(b);
        assertEquals("Old", b.name());
        assertFalse(b.isPublic());
        assertTrue(b.isChanging());
        assertEquals(2, b.cells().size());
        CellSettings c0 = b.cells().get(0);
        assertEquals("minecraft:emerald", c0.openItem().getStringOr("id", ""));
        assertEquals("minecraft:gold_ingot", c0.upgradeItem().getStringOr("id", ""));
        assertEquals(1, c0.upgradeItem().getByteOr("Count", (byte) 0));
        assertEquals(27, c0.startSlots());
        assertEquals(54, c0.maxSlots());
        CellSettings c1 = b.cells().get(1);
        assertEquals(27, c1.maxSlots());
        assertTrue(c1.openItem().isEmpty());
        CompoundTag saved = b.save();
        assertTrue(saved.contains("BankCells"));
        assertFalse(saved.contains("StartSlots"));
        assertFalse(saved.contains("BankCurrency"));
    }

    @Test
    void original_form_keeps_items_beyond_max_slots() {
        CompoundTag old = new CompoundTag();
        old.putInt("BankID", 3);
        old.putInt("StartSlots", 1);
        old.putInt("MaxSlots", 1);
        CompoundTag far = stack("minecraft:emerald", 1);
        far.putByte("Slot", (byte) 2);
        old.put("BankCurrency", inv(far));
        Bank b = load(file(old)).bank(3);
        assertEquals(3, b.cells().size());
        assertEquals("minecraft:emerald", b.cells().get(2).openItem().getStringOr("id", ""));
    }

    private static CompoundTag inv(CompoundTag... items) {
        ListTag l = new ListTag();
        for (CompoundTag i : items) { l.add(i); }
        CompoundTag t = new CompoundTag();
        t.put("NpcMiscInv", l);
        return t;
    }

    @Test
    void new_registry_has_default_bank() {
        BankRegistry reg = new BankRegistry();
        Bank b = reg.bank(0);
        assertNotNull(b);
        assertEquals("Default Bank", b.name());
        assertEquals(2, b.cells().size());
        assertEquals(27, b.cells().get(0).startSlots());
        assertEquals(54, b.cells().get(0).maxSlots());
        assertEquals("minecraft:gold_ingot", b.cells().get(0).upgradeItem().getStringOr("id", ""));
        assertEquals(9, b.cells().get(1).startSlots());
        assertEquals(27, b.cells().get(1).maxSlots());
        assertEquals("minecraft:diamond", b.cells().get(1).openItem().getStringOr("id", ""));
        assertEquals(2, b.cells().get(1).upgradeItem().getByteOr("Count", (byte) 0));
        assertTrue(reg.holdsOnlyDefaults());
        assertNull(reg.bank(1));
    }

    @Test
    void ids_never_reused() {
        BankRegistry reg = new BankRegistry();
        Bank one = reg.save(Bank.createDefault(-1));
        assertEquals(1, one.id());
        assertEquals("Default Bank_", one.name());
        assertFalse(reg.holdsOnlyDefaults());
        assertTrue(reg.remove(1));
        assertFalse(reg.remove(1));
        assertEquals(2, reg.save(Bank.createDefault(-1)).id());
        BankRegistry back = load(encode(reg));
        assertEquals(3, back.save(Bank.createDefault(-1)).id());
    }

    @Test
    void remove_keeps_public_contents() {
        BankRegistry reg = new BankRegistry();
        Bank one = reg.save(Bank.createDefault(-1));
        BankContents c = reg.publicContents(one.id());
        c.setSlots(0, 9);
        c.items(0).add(stack("minecraft:emerald", 1));
        reg.remove(one.id());
        BankRegistry back = load(encode(reg));
        assertEquals(9, back.publicContents(1).slots(0));
        assertEquals(1, back.publicContents(1).items(0).size());
    }

    @Test
    void contents_round_trip_and_old_key() {
        CompoundTag item = stack("minecraft:emerald", 1);
        item.putByte("Slot", (byte) 0);
        CompoundTag ceil = new CompoundTag();
        ceil.putInt("ceil", 1);
        ceil.putInt("slots", 9);
        ceil.put("NpcMiscInv", inv(item).getListOrEmpty("NpcMiscInv"));
        ListTag ceils = new ListTag();
        ceils.add(ceil);
        CompoundTag in = new CompoundTag();
        in.putInt("id", 0);
        in.put("ceils", ceils);
        BankContents c = new BankContents(in);
        assertEquals(0, c.bankId());
        assertEquals(9, c.slots(1));
        assertEquals(0, c.slots(0));
        assertFalse(c.isEmpty());
        assertEquals(item, c.items(1).getCompoundOrEmpty(0));
        CompoundTag out = c.save();
        assertTrue(out.contains("cells"));
        assertFalse(out.contains("ceils"));
        BankContents again = new BankContents(out);
        assertEquals(9, again.slots(1));
        assertEquals(item, again.items(1).getCompoundOrEmpty(0));
        BankContents fresh = new BankContents(5);
        assertTrue(fresh.isEmpty());
        fresh.setSlots(2, 27);
        assertEquals(27, fresh.slots(2));
        assertTrue(fresh.isEmpty());
    }

    @Test
    void registry_keeps_public_data_and_import_marker() {
        BankRegistry reg = new BankRegistry();
        reg.publicContents(0).setSlots(0, 27);
        reg.markImported(99L);
        BankRegistry back = load(encode(reg));
        assertEquals(27, back.publicContents(0).slots(0));
        assertEquals(99L, back.imported1122().getAsLong());
    }

    @Test
    void replace_content_loads_file_data() {
        BankRegistry reg = new BankRegistry();
        reg.replaceContent(file(bank("BankCells")));
        assertNull(reg.bank(0));
        checkCells(reg.bank(4));
        assertEquals(5, reg.save(Bank.createDefault(-1)).id());
    }
}
