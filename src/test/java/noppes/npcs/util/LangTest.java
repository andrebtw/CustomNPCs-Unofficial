package noppes.npcs.util;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class LangTest {

    /** DamageSource.getLocalizedDeathMessage uses .item when the killer's held item is renamed. */
    @Test
    void npcDeathMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        for (String key : new String[] {"death.attack.npc", "death.attack.npc.player", "death.attack.npc.item"}) {
            assertTrue(lang.has(key), key);
        }
    }
}
