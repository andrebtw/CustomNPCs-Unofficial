package noppes.npcs.mail;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;

/**
 * A player's mailbox, 1.12.2 {@code PlayerMailData}. A player data attachment ({@code NpcAttachments.MAIL_DATA}) under
 * the 1.12.2 key {@code MailData: [<mail>]}. Mail is identified by {@code TimeWhenReceived}, unique per mailbox.
 */
public final class PlayerMailData {

    public static final MapCodec<PlayerMailData> CODEC =
            CompoundTag.CODEC.listOf().optionalFieldOf("MailData", List.of()).xmap(entries -> {
                PlayerMailData data = new PlayerMailData();
                entries.forEach(e -> data.mails.add(new PlayerMail(e)));
                return data;
            }, data -> data.mails.stream().map(PlayerMail::save).toList());

    private final List<PlayerMail> mails = new ArrayList<>();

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
