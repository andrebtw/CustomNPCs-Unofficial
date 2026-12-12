package noppes.npcs.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

class PlayerMailTest {

    /** A mail as 1.12.2 {@code PlayerMail.save} wrote it, plus the 1.12.2 {@code MailQuestTitle} this port ignores. */
    private static CompoundTag legacyMail() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Subject", "Hello");
        tag.putString("Sender", "Steve");
        CompoundTag message = new CompoundTag();
        ListTag pages = new ListTag();
        pages.add(StringTag.valueOf("page one"));
        pages.add(StringTag.valueOf("page two"));
        message.put("pages", pages);
        tag.put("Message", message);
        tag.putBoolean("BeenRead", true);
        tag.putBoolean("Returned", true);
        tag.putLong("TimeWillCome", 150000L);
        tag.putLong("TimeWhenReceived", 1000L);
        tag.putInt("MailQuest", 7);
        tag.putString("MailQuestTitle", "Firewood");
        CompoundTag item = new CompoundTag();
        item.putByte("Slot", (byte) 2);
        item.putString("id", "minecraft:stick");
        item.putInt("count", 3);
        ListTag items = new ListTag();
        items.add(item);
        tag.put("MailItems", items);
        tag.putInt("Money", 30);
        tag.putInt("Donat", 4);
        tag.putInt("Ransom", 20);
        return tag;
    }

    @Test
    void loads_1122_mail() {
        CompoundTag tag = legacyMail();
        PlayerMail mail = new PlayerMail(tag);

        assertEquals("Hello", mail.subject());
        assertEquals("Steve", mail.sender());
        assertNull(mail.senderUuid());
        assertEquals(List.of("page one", "page two"), mail.pages());
        assertTrue(mail.read());
        assertTrue(mail.returned());
        assertEquals(150000L, mail.delay());
        assertEquals(1000L, mail.receivedAt());
        assertEquals(7, mail.questId());
        assertEquals(1, mail.items().size());
        assertEquals("minecraft:stick", mail.items().getCompoundOrEmpty(0).getStringOr("id", "?"));
        assertEquals(30, mail.money());
        assertEquals(4, mail.donat());
        assertEquals(20, mail.ransom());
        assertTrue(mail.isValid());
        assertEquals(tag, mail.save(), "every key kept, MailQuestTitle included");
        assertEquals("Firewood", mail.copy().save().getStringOr("MailQuestTitle", "?"));

        PlayerMail empty = new PlayerMail();
        assertEquals(-1, empty.questId(), "no MailQuest: none");
        assertFalse(empty.isValid());
        UUID sender = UUID.randomUUID();
        empty.setSenderUuid(sender);
        assertEquals(sender, empty.senderUuid());

        CompoundTag noMessage = legacyMail();
        noMessage.remove("Message");
        assertFalse(new PlayerMail(noMessage).isValid(), "1.12.2 isValid needs a message");

        ListTag list = new ListTag();
        list.add(tag);
        CompoundTag root = new CompoundTag();
        root.put("MailData", list);
        PlayerMailData data = PlayerMailData.CODEC
                .decode(NbtOps.INSTANCE, NbtOps.INSTANCE.getMap(root).getOrThrow()).getOrThrow();
        assertEquals("Hello", data.get(1000L).subject());
        Tag written = PlayerMailData.CODEC.encode(data, NbtOps.INSTANCE, NbtOps.INSTANCE.mapBuilder())
                .build(new CompoundTag()).getOrThrow();
        assertEquals(root, written);
    }

    @Test
    void legacy_absolute_delay_converted() {
        assertEquals(150000L, PlayerMail.delayFromLegacy(1000L, 151000L));
        long received = 1_700_000_000_000L; // a real TimeWhenReceived: wall-clock millis
        assertEquals(150000L, PlayerMail.delayFromLegacy(received, received + 150000L), "absolute: converted");
        assertEquals(150000L, PlayerMail.delayFromLegacy(received, 150000L), "already a delay: unchanged");
        assertEquals(0L, PlayerMail.delayFromLegacy(received, 0L), "arrived at once: unchanged");
    }

    @Test
    void ids_unique_in_mailbox() {
        PlayerMailData data = new PlayerMailData();
        PlayerMail first = new PlayerMail();
        first.setReceivedAt(5000L);
        PlayerMail second = new PlayerMail();
        second.setReceivedAt(5000L);
        data.add(first);
        data.add(second);

        assertEquals(2, data.mails().size());
        assertNotEquals(data.mails().get(0).receivedAt(), data.mails().get(1).receivedAt());
        assertSame(data.mails().get(0), data.get(data.mails().get(0).receivedAt()));
        assertSame(data.mails().get(1), data.get(data.mails().get(1).receivedAt()));
    }

    @Test
    void arrival() {
        PlayerMail mail = new PlayerMail();
        mail.setReceivedAt(10_000L);
        mail.setDelay(120_000L);

        assertFalse(Mails.arrived(mail, 10_000L, false), "just sent");
        assertFalse(Mails.arrived(mail, 129_999L, false), "a millisecond early");
        assertTrue(Mails.arrived(mail, 130_000L, false), "at the delay");
        assertTrue(Mails.arrived(mail, 10_000L, true), "creative: at once");
    }
}
