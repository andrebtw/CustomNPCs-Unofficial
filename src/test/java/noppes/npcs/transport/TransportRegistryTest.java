package noppes.npcs.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class TransportRegistryTest {

    private static CompoundTag file() {
        CompoundTag loc = new CompoundTag();
        loc.putInt("Id", 7);
        loc.putString("Name", "Port");
        loc.putInt("Type", 1);
        loc.putInt("Dimension", -1);
        loc.putDouble("PosX", 10.0);
        loc.putDouble("PosY", 64.0);
        loc.putDouble("PosZ", -3.0);
        loc.putLong("Cost", 25L);
        loc.putFloat("PlayerYaw", 90.0f);
        loc.putFloat("PlayerPitch", 10.0f);
        loc.putString("Extra", "kept");
        ListTag locs = new ListTag();
        locs.add(loc);
        CompoundTag cat = new CompoundTag();
        cat.putInt("CategoryId", 2);
        cat.putString("CategoryTitle", "Towns");
        cat.put("CategoryLocations", locs);
        ListTag cats = new ListTag();
        cats.add(cat);
        CompoundTag root = new CompoundTag();
        root.putInt("lastID", 7);
        root.put("NPCTransportCategories", cats);
        return root;
    }

    private static TransportRegistry load(CompoundTag tag) {
        return TransportRegistry.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
    }

    private static CompoundTag encode(TransportRegistry reg) {
        return (CompoundTag) TransportRegistry.CODEC.encodeStart(NbtOps.INSTANCE, reg).getOrThrow();
    }

    @Test
    void loads_1122_shape() {
        TransportRegistry reg = load(file());
        TransportLocation port = reg.location(7);
        assertNotNull(port);
        assertSame(port, reg.category(2).locations().get(7));
        assertEquals("Port", port.name());
        assertTrue(port.isDefault());
        assertEquals(new BlockPos(10, 64, -3), port.pos());
        assertEquals(25L, port.cost());
        assertEquals(90.0f, port.yaw());
        assertEquals(10.0f, port.pitch());
        assertNull(port.npc());
        assertEquals(Level.NETHER, TransportLocation.level(port.dimension()).orElseThrow());
        assertNull(reg.category(1));
        CompoundTag out = encode(reg);
        assertEquals(7, out.getIntOr("lastID", 0));
        CompoundTag back = out.getListOrEmpty("NPCTransportCategories").getCompoundOrEmpty(0)
                .getListOrEmpty("CategoryLocations").getCompoundOrEmpty(0);
        assertEquals("kept", back.getStringOr("Extra", ""));
    }

    private static void assertSame(Object a, Object b) {
        org.junit.jupiter.api.Assertions.assertSame(a, b);
    }

    @Test
    void new_registry_has_default_category() {
        TransportRegistry reg = new TransportRegistry();
        assertEquals("Default", reg.category(1).title());
        assertTrue(reg.holdsOnlyDefaults());
        reg.saveLocation(1, new TransportLocation());
        assertFalse(reg.holdsOnlyDefaults());
    }

    @Test
    void npc_and_cost_items_read_1122_keys() {
        CompoundTag t = new CompoundTag();
        t.putLong("NpcUUIDMost", 1L);
        t.putLong("NpcUUIDLeast", 2L);
        CompoundTag inv = new CompoundTag();
        ListTag items = new ListTag();
        items.add(new CompoundTag());
        inv.put("NpcMiscInv", items);
        t.put("CostInv", inv);
        TransportLocation loc = new TransportLocation(t);
        assertEquals(new java.util.UUID(1L, 2L), loc.npc());
        assertEquals(1, loc.costItems().size());
    }

    @Test
    void save_allocates_ids_and_unique_names() {
        TransportRegistry reg = load(file());
        TransportLocation a = new TransportLocation();
        a.setName("Other");
        assertEquals(8, reg.saveLocation(2, a).id());
        TransportLocation b = new TransportLocation();
        b.setName("port");
        assertEquals("port_", reg.saveLocation(2, b).name());
        assertEquals(9, b.id());
        a.setName("Other");
        assertEquals("Other", reg.saveLocation(2, a).name());
        assertSame(a, reg.byName("OTHER"));
        assertEquals(9, encode(reg).getIntOr("lastID", 0));
    }

    @Test
    void remove_last_category_refused() {
        TransportRegistry reg = new TransportRegistry();
        assertFalse(reg.removeCategory(1));
        assertEquals(2, reg.saveCategory(-1, "").id);
        assertEquals("Default", reg.category(2).title());
        assertTrue(reg.removeCategory(1));
        assertFalse(reg.removeCategory(2));
    }

    @Test
    void move_between_categories() {
        TransportRegistry reg = load(file());
        reg.saveCategory(1, "Default");
        TransportLocation port = reg.location(7);
        reg.saveLocation(1, port);
        assertTrue(reg.category(2).locations().isEmpty());
        assertSame(port, reg.category(1).locations().get(7));
        assertTrue(reg.removeLocation(7));
        assertNull(reg.location(7));
        assertFalse(reg.removeLocation(7));
    }

    @Test
    void unknown_dimension_is_unusable() {
        assertTrue(TransportLocation.level(7).isEmpty());
        assertEquals(Level.OVERWORLD, TransportLocation.level(0).orElseThrow());
        assertEquals(Level.END, TransportLocation.level(1).orElseThrow());
    }

    @Test
    void imported_marker_round_trips() {
        TransportRegistry reg = new TransportRegistry();
        assertTrue(reg.imported1122().isEmpty());
        reg.markImported(123L);
        assertEquals(123L, load(encode(reg)).imported1122().getAsLong());
    }

    @Test
    void lastid_below_max_id_does_not_reuse() {
        CompoundTag tag = file();
        tag.putInt("lastID", 3);
        TransportRegistry reg = load(tag);
        TransportLocation fresh = new TransportLocation();
        fresh.setName("Fresh");
        assertEquals(8, reg.saveLocation(2, fresh).id());
        assertEquals("Port", reg.location(7).name());
    }

    @Test
    void duplicate_category_id_keeps_first() {
        CompoundTag tag = file();
        ListTag cats = tag.getListOrEmpty("NPCTransportCategories");
        CompoundTag dup = new CompoundTag();
        dup.putInt("CategoryId", 2);
        dup.putString("CategoryTitle", "Again");
        cats.add(dup);
        TransportRegistry reg = load(tag);
        assertEquals("Towns", reg.category(2).title());
        assertSame(reg.location(7), reg.category(2).locations().get(7));
    }

    @Test
    void explicit_id_raises_next_id() {
        TransportRegistry reg = new TransportRegistry();
        CompoundTag t = new CompoundTag();
        t.putInt("Id", 20);
        t.putString("Name", "Far");
        reg.saveLocation(1, new TransportLocation(t));
        TransportLocation next = new TransportLocation();
        next.setName("Next");
        assertEquals(21, reg.saveLocation(1, next).id());
    }
}
