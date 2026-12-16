package noppes.npcs.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NpcLinesTest {

    @Test
    void playerNpcAndColourCodesAreReplaced() {
        assertEquals("Hi Steve, I am Bob §aok", NpcLines.format("Hi {player}, I am @npc &aok", "Steve", "Bob"));
    }

    @Test
    void atPIsThePlayer() {
        assertEquals("Steve and Steve", NpcLines.format("@p and {player}", "Steve", "Bob"));
    }

    @Test
    void textWithoutPlaceholdersIsUnchanged() {
        assertEquals("plain text", NpcLines.format("plain text", "Steve", "Bob"));
    }

    @Test
    void blankIsSpacesAndTabsOnly() {
        assertEquals(true, NpcLines.isBlank(" \t "));
        assertEquals(true, NpcLines.isBlank(""));
        assertEquals(false, NpcLines.isBlank(" a "));
    }

    @Test
    void emptyTextStaysEmpty() {
        assertEquals("", NpcLines.format("", "Steve", "Bob"));
    }
}
