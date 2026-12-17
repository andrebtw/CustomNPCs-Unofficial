package noppes.npcs.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LegacyItemsNoteTest {

    @Test
    void a_kept_stack_note_does_not_say_dropped() {
        String kept = "inv slot 1: the 1.12.2 soulstone tag does not convert; it is kept in custom_data";
        assertEquals(kept, LegacyItems.describeNote(kept));
        String keptUpgraded = "inv slot 2: the upgraded minecraft:stick does not load; its 1.12.2 tag is kept in custom_data";
        assertEquals(keptUpgraded, LegacyItems.describeNote(keptUpgraded));
    }

    @Test
    void a_removed_item_note_says_dropped() {
        assertEquals("dropped item othermod:widget (inv slot 1, does not load)",
                LegacyItems.describeNote("item othermod:widget (inv slot 1, does not load)"));
        assertEquals("dropped malformed NpcInv entry 0", LegacyItems.describeNote("malformed NpcInv entry 0"));
    }
}
