package noppes.npcs.mail;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;

/**
 * A player's mailbox, 1.12.2 {@code PlayerMailData}. A player data attachment ({@code NpcAttachments.MAIL_DATA}) under
 * the 1.12.2 key {@code MailData: [<mail>]}. Mail is identified by {@code TimeWhenReceived}, unique per mailbox.
 * {@code OutboxReceived: [{Id, Time}]} lists the outbox mails already copied in (see {@link MailOutbox}).
 */
public final class PlayerMailData {

    private static final Codec<Received> RECEIVED_CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("Id").forGetter(Received::id),
            Codec.LONG.fieldOf("Time").forGetter(Received::time)).apply(i, Received::new));

    public static final MapCodec<PlayerMailData> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            CompoundTag.CODEC.listOf().optionalFieldOf("MailData", List.of())
                    .forGetter(data -> data.mails.stream().map(PlayerMail::save).toList()),
            RECEIVED_CODEC.listOf().optionalFieldOf("OutboxReceived", List.of()).forGetter(data -> data.received))
            .apply(i, (entries, ids) -> {
                PlayerMailData data = new PlayerMailData();
                entries.forEach(e -> data.mails.add(new PlayerMail(e)));
                data.received.addAll(ids);
                return data;
            }));

    private final List<PlayerMail> mails = new ArrayList<>();
    private final List<Received> received = new ArrayList<>();

    /** An outbox mail already copied into this mailbox ({@code OutboxReceived[{Id, Time}]}). */
    public record Received(String id, long time) {}

    public List<Received> received() {
        return received;
    }

    public boolean hasReceived(String id) {
        return received.stream().anyMatch(r -> r.id().equals(id));
    }

    /** Remembers that the outbox mail with this id was copied here at {@code time}. */
    public void markReceived(String id, long time) {
        if (!hasReceived(id)) { received.add(new Received(id, time)); }
    }

    /** Forgets the received ids from before {@code cutoffMillis}. */
    public void pruneReceived(long cutoffMillis) {
        received.removeIf(r -> r.time() < cutoffMillis);
    }

    /** The mails, oldest delivery first; the live list (remove from it to delete). */
    public List<PlayerMail> mails() {
        return mails;
    }

    @Nullable
    public PlayerMail get(long receivedAt) {
        for (PlayerMail mail : mails) {
            if (mail.receivedAt() == receivedAt) { return mail; }
        }
        return null;
    }

    /** Adds the mail as given, its {@code TimeWhenReceived} lowered until no other mail here has it (1.12.2). */
    public void add(PlayerMail mail) {
        while (get(mail.receivedAt()) != null) {
            mail.setReceivedAt(mail.receivedAt() - 1L);
        }
        mails.add(mail);
    }

    public boolean isEmpty() {
        return mails.isEmpty();
    }
}
