package noppes.npcs.mail;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Mail for players who were not online when it was sent (1.12.2 wrote straight into the offline player's file). Saved
 * on the overworld as {@code customnpcs_mail_outbox}: {@code {Outbox: [{UUID: string, MailData: [<mail>]}]}}. Each
 * mail has an {@code OutboxId}. Each player's mail is copied into their mailbox at their next login
 * ({@link Mails#onLogin}); the entry stays until the player's file is written ({@link #confirm}), so a copy lost with
 * the file is delivered again, and a copy that was saved is not ({@link PlayerMailData#hasReceived}). An entry older
 * than {@link Mails#OUTBOX_EXPIRE_DAYS} days is dropped ({@link #expire}).
 */
public final class MailOutbox extends SavedData {

    public static final Codec<MailOutbox> CODEC = CompoundTag.CODEC.xmap(MailOutbox::fromTag, MailOutbox::toTag);
    public static final SavedDataType<MailOutbox> TYPE =
            new SavedDataType<>("customnpcs_mail_outbox", MailOutbox::new, CODEC);

    private final Map<UUID, List<PlayerMail>> waiting = new LinkedHashMap<>();

    public static MailOutbox get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    /** Adds a copy of the mail under a fresh {@code OutboxId} (a returned mail may carry the id of its first trip). */
    public void add(UUID player, PlayerMail mail) {
        PlayerMail copy = mail.copy();
        copy.setOutboxId(UUID.randomUUID().toString());
        waiting.computeIfAbsent(player, k -> new ArrayList<>()).add(copy);
        setDirty();
    }

    /** The player's waiting mail, read-only; empty when there is none. */
    public List<PlayerMail> waiting(UUID player) {
        List<PlayerMail> mails = waiting.get(player);
        return mails == null ? List.of() : java.util.Collections.unmodifiableList(mails);
    }

    /** Drops the player's mails whose {@code OutboxId} is in {@code ids}. */
    public void confirm(UUID player, Set<String> ids) {
        List<PlayerMail> mails = waiting.get(player);
        if (mails == null || !mails.removeIf(m -> ids.contains(m.outboxId()))) { return; }
        if (mails.isEmpty()) { waiting.remove(player); }
        setDirty();
    }

    /** A mail {@link #expire} dropped, and whose it was. */
    public record Expired(UUID player, PlayerMail mail) {}

    /** Drops every mail sent more than {@link Mails#OUTBOX_EXPIRE_DAYS} days before {@code nowMillis}. */
    public List<Expired> expire(long nowMillis) {
        long limit = Mails.OUTBOX_EXPIRE_MILLIS;
        List<Expired> dropped = new ArrayList<>();
        var players = waiting.entrySet().iterator();
        while (players.hasNext()) {
            var entry = players.next();
            entry.getValue().removeIf(m -> {
                if (nowMillis - m.receivedAt() <= limit) { return false; }
                dropped.add(new Expired(entry.getKey(), m));
                return true;
            });
            if (entry.getValue().isEmpty()) { players.remove(); }
        }
        if (!dropped.isEmpty()) { setDirty(); }
        return dropped;
    }

    /** The player's waiting mail, removed from the outbox at once (no longer used by delivery); empty when none. */
    public List<PlayerMail> take(UUID player) {
        List<PlayerMail> mails = waiting.remove(player);
        if (mails == null) { return List.of(); }
        setDirty();
        return mails;
    }

    private static MailOutbox fromTag(CompoundTag tag) {
        MailOutbox outbox = new MailOutbox();
        boolean assigned = false;
        for (Tag t : tag.getListOrEmpty("Outbox")) {
            if (!(t instanceof CompoundTag entry)) { continue; }
            UUID uuid;
            try {
                uuid = UUID.fromString(entry.getStringOr("UUID", ""));
            } catch (IllegalArgumentException e) {
                continue;
            }
            List<PlayerMail> mails = outbox.waiting.computeIfAbsent(uuid, k -> new ArrayList<>());
            for (Tag m : entry.getListOrEmpty("MailData")) {
                if (!(m instanceof CompoundTag tagMail)) { continue; }
                PlayerMail mail = new PlayerMail(tagMail);
                if (mail.outboxId().isEmpty()) {
                    // stable across reloads of the same file: a random id would not match the one a player file
                    // saved before a crash recorded; the position keeps two identical mails apart
                    String key = uuid + "#" + mails.size() + "#" + mail.receivedAt();
                    mail.setOutboxId(UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString());
                    assigned = true;
                }
                mails.add(mail);
            }
        }
        outbox.setDirty(assigned); // the ids reach the disk at the next level save
        return outbox;
    }

    private static CompoundTag toTag(MailOutbox outbox) {
        ListTag list = new ListTag();
        outbox.waiting.forEach((uuid, mails) -> {
            CompoundTag entry = new CompoundTag();
            entry.putString("UUID", uuid.toString());
            ListTag mailList = new ListTag();
            mails.forEach(m -> mailList.add(m.save()));
            entry.put("MailData", mailList);
            list.add(entry);
        });
        CompoundTag tag = new CompoundTag();
        tag.put("Outbox", list);
        return tag;
    }
}
