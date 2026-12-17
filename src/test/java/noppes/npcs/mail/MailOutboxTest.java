package noppes.npcs.mail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.Test;

class MailOutboxTest {

    private static final long DAY = 86_400_000L;
    private static final long NOW = 1_000_000L * DAY;

    private static PlayerMail mail(String subject, long sentAt) {
        PlayerMail mail = new PlayerMail();
        mail.setSubject(subject);
        mail.setSender("Mayor");
        mail.setPages(List.of("page"));
        mail.setReceivedAt(sentAt);
        return mail;
    }

    /** The outbox written and read back, as the level save does. */
    private static MailOutbox reload(MailOutbox outbox) {
        CompoundTag saved = (CompoundTag) MailOutbox.CODEC.encodeStart(NbtOps.INSTANCE, outbox).getOrThrow();
        return MailOutbox.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
    }

    @Test
    void add_assigns_a_distinct_outbox_id() {
        MailOutbox outbox = new MailOutbox();
        UUID player = UUID.randomUUID();
        outbox.add(player, mail("a", NOW));
        outbox.add(player, mail("b", NOW));
        List<PlayerMail> waiting = outbox.waiting(player);
        assertFalse(waiting.get(0).outboxId().isEmpty());
        assertFalse(waiting.get(1).outboxId().isEmpty());
        assertNotEquals(waiting.get(0).outboxId(), waiting.get(1).outboxId());
    }

    @Test
    void add_gives_a_mail_with_an_old_id_a_new_one() {
        MailOutbox outbox = new MailOutbox();
        UUID player = UUID.randomUUID();
        PlayerMail returned = mail("a", NOW);
        returned.setOutboxId("old-id");
        outbox.add(player, returned);
        assertNotEquals("old-id", outbox.waiting(player).get(0).outboxId());
    }

    @Test
    void entry_loaded_without_an_id_gets_one_and_keeps_it() {
        UUID player = UUID.randomUUID();
        CompoundTag entry = new CompoundTag();
        entry.putString("UUID", player.toString());
        ListTag mails = new ListTag();
        mails.add(mail("legacy", NOW).save());
        entry.put("MailData", mails);
        ListTag list = new ListTag();
        list.add(entry);
        CompoundTag tag = new CompoundTag();
        tag.put("Outbox", list);

        MailOutbox loaded = MailOutbox.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
        String id = loaded.waiting(player).get(0).outboxId();
        assertFalse(id.isEmpty());
        assertEquals(id, reload(loaded).waiting(player).get(0).outboxId(), "the id survives a save");
    }

    private static CompoundTag idLessTag(UUID player, PlayerMail... mails) {
        CompoundTag entry = new CompoundTag();
        entry.putString("UUID", player.toString());
        ListTag list = new ListTag();
        for (PlayerMail m : mails) { list.add(m.save()); }
        entry.put("MailData", list);
        ListTag outbox = new ListTag();
        outbox.add(entry);
        CompoundTag tag = new CompoundTag();
        tag.put("Outbox", outbox);
        return tag;
    }

    @Test
    void ids_assigned_at_load_are_the_same_on_every_load_and_distinct_per_mail() {
        UUID player = UUID.randomUUID();
        CompoundTag tag = idLessTag(player, mail("same", NOW), mail("same", NOW));
        List<PlayerMail> first = MailOutbox.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().waiting(player);
        List<PlayerMail> second = MailOutbox.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().waiting(player);
        assertEquals(first.get(0).outboxId(), second.get(0).outboxId(), "stable across loads");
        assertEquals(first.get(1).outboxId(), second.get(1).outboxId(), "stable across loads");
        assertNotEquals(first.get(0).outboxId(), first.get(1).outboxId(), "identical mails do not collide");
    }

    @Test
    void confirm_drops_only_the_listed_ids() {
        MailOutbox outbox = new MailOutbox();
        UUID player = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        outbox.add(player, mail("a", NOW));
        outbox.add(player, mail("b", NOW));
        outbox.add(other, mail("c", NOW));
        String first = outbox.waiting(player).get(0).outboxId();

        outbox.confirm(player, Set.of(first, outbox.waiting(other).get(0).outboxId()));

        assertEquals(List.of("b"), outbox.waiting(player).stream().map(PlayerMail::subject).toList());
        assertEquals(1, outbox.waiting(other).size(), "another player's mail is not touched");
        outbox.confirm(player, Set.of(outbox.waiting(player).get(0).outboxId()));
        assertTrue(outbox.waiting(player).isEmpty());
    }

    @Test
    void expire_drops_entries_older_than_90_days_and_keeps_newer() {
        MailOutbox outbox = new MailOutbox();
        UUID player = UUID.randomUUID();
        outbox.add(player, mail("old", NOW - 91 * DAY));
        outbox.add(player, mail("recent", NOW - 89 * DAY));

        List<MailOutbox.Expired> dropped = outbox.expire(NOW);

        assertEquals(List.of("recent"), outbox.waiting(player).stream().map(PlayerMail::subject).toList());
        assertEquals(1, dropped.size());
        assertEquals("old", dropped.get(0).mail().subject());
        assertEquals(player, dropped.get(0).player());
        assertTrue(outbox.expire(NOW).isEmpty(), "nothing more to drop");
    }

    @Test
    void received_ids_round_trip_and_prune() {
        PlayerMailData data = new PlayerMailData();
        data.markReceived("old", NOW - 100 * DAY);
        data.markReceived("new", NOW - 10 * DAY);
        PlayerMailData loaded = PlayerMailData.CODEC.codec().parse(NbtOps.INSTANCE,
                PlayerMailData.CODEC.codec().encodeStart(NbtOps.INSTANCE, data).getOrThrow()).getOrThrow();
        assertTrue(loaded.hasReceived("old") && loaded.hasReceived("new"));

        loaded.pruneReceived(NOW - 90 * DAY);
        assertFalse(loaded.hasReceived("old"));
        assertTrue(loaded.hasReceived("new"));
    }
}
