package noppes.npcs.mail;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * player's mail moves into their mailbox at their next login ({@link Mails#onLogin}).
 */
public final class MailOutbox extends SavedData {

    public static final Codec<MailOutbox> CODEC = CompoundTag.CODEC.xmap(MailOutbox::fromTag, MailOutbox::toTag);
    public static final SavedDataType<MailOutbox> TYPE =
            new SavedDataType<>("customnpcs_mail_outbox", MailOutbox::new, CODEC);

    private final Map<UUID, List<PlayerMail>> waiting = new LinkedHashMap<>();

    public static MailOutbox get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public void add(UUID player, PlayerMail mail) {
        waiting.computeIfAbsent(player, k -> new ArrayList<>()).add(mail.copy());
        setDirty();
    }

    /** The player's waiting mail, removed from the outbox; empty when there is none. */
    public List<PlayerMail> take(UUID player) {
        List<PlayerMail> mails = waiting.remove(player);
        if (mails == null) { return List.of(); }
        setDirty();
        return mails;
    }

    private static MailOutbox fromTag(CompoundTag tag) {
        MailOutbox outbox = new MailOutbox();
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
                if (m instanceof CompoundTag mail) { mails.add(new PlayerMail(mail)); }
            }
        }
        outbox.setDirty(false);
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
