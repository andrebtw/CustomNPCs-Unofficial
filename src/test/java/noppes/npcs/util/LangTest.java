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

    /** Player messages of the server-side quest rules (stage 2d-3 ruling 12), with the 1.12.2 text. */
    @Test
    void questMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        for (String key : new String[] {"quest.newquest", "quest.completed", "quest.finished",
                "quest.message.kill.0", "quest.message.kill.1", "quest.message.craft.0", "quest.message.craft.1",
                "quest.message.manual.0", "quest.message.manual.1", "quest.message.location.0",
                "quest.message.location.1", "faction.increasepoints", "faction.decreasepoints"}) {
            assertTrue(lang.has(key), key);
        }
    }

    /** Transporter messages (stage 2d-4); the 1.12.2 texts, with the broken colour codes written as {@code §c}. */
    @Test
    void transporterMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        for (String key : new String[] {"transporter.go.way", "transporter.hover.not.money",
                "transporter.hover.not.item", "transporter.unlock"}) {
            assertTrue(lang.has(key), key);
        }
        assertTrue(lang.get("transporter.hover.not.money").getAsString().startsWith("\u00a7c"));
        assertTrue(lang.get("transporter.hover.not.item").getAsString().startsWith("\u00a7c"));
    }

    /** Bank messages (stage 2d-4); the 1.12.2 texts. */
    @Test
    void bankMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        for (String key : new String[] {"message.bank.not.access", "bank.hover.changed.false",
                "hover.operation.not.items", "hover.operation.not.money", "hover.operation.not.donat"}) {
            assertTrue(lang.has(key), key);
        }
        assertTrue(lang.get("hover.operation.not.money").getAsString().startsWith("\u00a7c"));
        assertTrue(lang.get("message.bank.not.access").getAsString().contains("You cannot use this bank"));
    }

    /** Mail messages (stage 2d-4); the 1.12.2 texts. */
    @Test
    void mailMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        for (String key : new String[] {"mailbox.returned", "mailbox.error.return.player", "mailbox.error.return.offline"}) {
            assertTrue(lang.has(key), key);
        }
        assertTrue(lang.get("mailbox.returned").getAsString().equals("(refunds)"));
        assertTrue(lang.get("mailbox.error.return.player").getAsString().contains("has permanently left this world"));
        assertTrue(lang.get("mailbox.error.return.offline").getAsString()
                .equals("\u00a7e[\u00a72CustomNPCs\u00a7e]\u00a77: %s\u00a77 is not online; the letter stays in your mailbox"));
    }

    /** The 14 {@code /moneynpc} replies (stage 2d-4), the 1.12.2 texts: argument counts per key. */
    @Test
    void moneyCommandMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        java.util.Map<String, Integer> keys = new java.util.LinkedHashMap<>();
        for (String kind : new String[] {"money", "donat"}) {
            keys.put("command.money.add." + kind, 2 + 1);
            keys.put("command.money.add." + kind + ".player", 3 + 1);
            keys.put("command.money.get." + kind, 1 + 1);
            keys.put("command.money.get." + kind + ".player", 2 + 1);
            keys.put("command.money.set." + kind, 1 + 1);
            keys.put("command.money.set." + kind + ".player", 2 + 1);
        }
        keys.put("command.money.not.balance.0", 0);
        keys.put("command.money.not.balance.1", 2);
        assertTrue(keys.size() == 14);
        for (var key : keys.entrySet()) {
            assertTrue(lang.has(key.getKey()), key.getKey());
            String text = lang.get(key.getKey()).getAsString().replace("%%", "");
            int count = text.split("%s", -1).length - 1;
            assertTrue(count == key.getValue(), key.getKey() + " has " + count + " arguments");
        }
        assertTrue(lang.get("command.money.get.money").getAsString().equals("\u00a77Your\u00a7e coin\u00a77 balance:\u00a7r %s%s"));
    }

    /** Item, block and tooltip names (stage 2d-5), with the 1.12.2 text. */
    @Test
    void itemAndBlockNamesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        for (String key : new String[] {"item.customnpcs.npcmobcloner", "item.customnpcs.npcscripter",
                "item.customnpcs.npcmounter", "item.customnpcs.npcteleporter", "item.customnpcs.npcsoulstoneempty",
                "item.customnpcs.npcsoulstonefilled", "item.customnpcs.npcmovingpath", "block.customnpcs.npcwaypoint",
                "block.customnpcs.npcborder", "block.customnpcs.npcredstoneblock", "block.customnpcs.npcmailbox",
                "block.customnpcs.npccarpentybench", "info.item.cloner", "info.item.cloner.empty.0",
                "info.item.cloner.empty.1", "info.item.cloner.set.0", "info.item.cloner.set.1",
                "info.item.mounter", "info.item.mounter.0", "info.item.moving.path", "info.item.moving.path.0",
                "info.item.moving.path.1", "info.item.moving.path.2", "info.item.moving.path.3",
                "info.item.moving.path.4", "info.item.moving.path.5", "info.item.moving.path.6", "ai.movingpath",
                "info.item.scripter", "info.item.scripter.0", "info.item.soulstone.0", "info.item.teleporter",
                "info.item.teleporter.0"}) {
            assertTrue(lang.has(key), key);
        }
    }

    /** Border messages (stage 2d-5), with the 1.12.2 text. */
    @Test
    void borderMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        assertTrue(lang.get("availability.areaNotAvailable").getAsString().equals("You can't go this way"));
        String copied = lang.get("copy.settings.adjacent.block").getAsString();
        assertTrue(copied.equals("\u00a78Settings from the neighboring block were copied and installed "
                + "[%s\u00a78, %s\u00a78, %s\u00a78]"), copied);
    }

    /** Soulstone messages (stage 2d-5); the 1.12.2 texts. */
    @Test
    void soulstoneMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        assertTrue(lang.get("error.failedToSpawn").getAsString().equals("Failed to spawn the NPC"));
        assertTrue(lang.get("availability.permission").getAsString().contains("permission"));
    }

    /** Pather messages (stage 2d-5): the 1.12.2 texts, each with its placeholders. */
    @Test
    void patherMessagesExist() throws Exception {
        var stream = LangTest.class.getResourceAsStream("/assets/customnpcs/lang/en_us.json");
        assertNotNull(stream);
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        assertTrue(lang.get("message.pather.register").getAsString().equals("Registered \"%s\" to your %s"));
        assertTrue(lang.get("message.pather.home").getAsString().startsWith("Changed home position x:%s y:%s z:%s"));
        assertTrue(lang.get("message.pather.added").getAsString().startsWith("Added point x:%s y:%s z:%s"));
        assertTrue(lang.get("message.pather.warn.added").getAsString().endsWith("moving: %s"));
    }
}
