package noppes.npcs.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import org.junit.jupiter.api.Test;

class CmdSlayTest {

    @Test
    void typesAreLowercasedAndTrailingNumberIsRange() throws CommandSyntaxException {
        var request = CmdSlay.parse("mobs Animals 30");
        assertEquals(List.of("mobs", "animals"), request.types());
        assertEquals(30, request.range());
    }

    @Test
    void rangeDefaultsTo120() throws CommandSyntaxException {
        var request = CmdSlay.parse("minecraft:Zombie");
        assertEquals(List.of("minecraft:zombie"), request.types());
        assertEquals(120, request.range());
    }

    @Test
    void aloneNumberOrEmptyHasNoType() {
        assertThrows(CommandSyntaxException.class, () -> CmdSlay.parse("30"));
        assertThrows(CommandSyntaxException.class, () -> CmdSlay.parse(""));
        assertThrows(CommandSyntaxException.class, () -> CmdSlay.parse("   "));
    }
}
