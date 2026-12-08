package noppes.npcs.command;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CmdNpcTest {

    @Test
    void underscoreAndPercentMatchSpaces() {
        assertTrue(CmdNpc.nameMatches("Bob Smith", "bob_smith"));
        assertTrue(CmdNpc.nameMatches("Bob Smith", "Bob%Smith"));
        assertTrue(CmdNpc.nameMatches("Bob Smith", "Bob Smith"));
    }

    @Test
    void literalUnderscoreMatchesItself() {
        assertTrue(CmdNpc.nameMatches("Guard_1", "guard_1"));
    }

    @Test
    void otherNamesDoNotMatch() {
        assertFalse(CmdNpc.nameMatches("Bob", "Bobby"));
        assertFalse(CmdNpc.nameMatches("Bob_Smith", "Bob Smith"));
    }
}
