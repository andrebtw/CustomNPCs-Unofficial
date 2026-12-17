package noppes.npcs.mail;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * One letter (1.12.2 {@code PlayerMail}), kept whole as its compound under the 1.12.2 keys {@code Subject, Sender,
 * Message{pages}, BeenRead, Returned, TimeWillCome, TimeWhenReceived, MailQuest, MailItems[{Slot}], Money, Donat,
 * Ransom}, plus the new {@code SenderUUID}; any other key (1.12.2 {@code MailQuestTitle}) survives. Items stay in the
 * 1.21.11 form the importers wrote. {@code TimeWillCome} is the delivery delay in millis after {@code
 * TimeWhenReceived} (1.12.2 stored it absolute, see {@link #delayFromLegacy}); {@code TimeWhenReceived} identifies the
 * mail within its mailbox.
 */
public final class PlayerMail {

    private final CompoundTag tag;

    public PlayerMail() {
        this(new CompoundTag());
    }

    /** A mail over a copy of {@code tag}. */
    public PlayerMail(CompoundTag tag) {
        this.tag = tag.copy();
    }

    /**
     * 1.12.2 {@code addMail} wrote {@code TimeWillCome} as an absolute time while every reader took it as a delay, so
     * no survival player ever got the mail: a {@code willCome} after {@code received} becomes the delay between them,
     * anything else is already a delay.
     */
    public static long delayFromLegacy(long received, long willCome) {
        return willCome > received ? willCome - received : willCome;
    }

    public String subject() { return tag.getStringOr("Subject", ""); }

    public void setSubject(String subject) { tag.putString("Subject", subject == null ? "" : subject); }

    public String sender() { return tag.getStringOr("Sender", ""); }

    public void setSender(String sender) { tag.putString("Sender", sender == null ? "" : sender); }

    /** The sending player's UUID, or null (1.12.2 mail, quest and dialog mail, or an unreadable value). */
    @Nullable
    public UUID senderUuid() {
        String value = tag.getStringOr("SenderUUID", "");
        if (value.isEmpty()) { return null; }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public void setSenderUuid(@Nullable UUID uuid) {
        if (uuid == null) {
            tag.remove("SenderUUID");
        } else {
            tag.putString("SenderUUID", uuid.toString());
        }
    }

    /** The text pages ({@code Message.pages}). */
    public List<String> pages() {
        List<String> pages = new ArrayList<>();
        for (Tag t : tag.getCompoundOrEmpty("Message").getListOrEmpty("pages")) {
            t.asString().ifPresent(pages::add);
        }
        return pages;
    }

    public void setPages(List<String> pages) {
        CompoundTag message = tag.getCompoundOrEmpty("Message").copy();
        ListTag list = new ListTag();
        pages.forEach(page -> list.add(StringTag.valueOf(page)));
        message.put("pages", list);
        tag.put("Message", message);
    }

    public boolean read() { return tag.getBooleanOr("BeenRead", false); }

    public void setRead(boolean read) { tag.putBoolean("BeenRead", read); }

    /** True once returned, its money taken or its ransom paid: it cannot be returned (1.12.2 hid the button). */
    public boolean returned() { return tag.getBooleanOr("Returned", false); }

    public void setReturned(boolean returned) { tag.putBoolean("Returned", returned); }

    /** {@code TimeWhenReceived}, wall-clock millis; the mail's id within its mailbox. */
    public long receivedAt() { return tag.getLongOr("TimeWhenReceived", 0L); }

    public void setReceivedAt(long millis) { tag.putLong("TimeWhenReceived", millis); }

    /** {@code TimeWillCome}: millis after {@link #receivedAt()} until the mail arrives. */
    public long delay() { return tag.getLongOr("TimeWillCome", 0L); }

    public void setDelay(long millis) { tag.putLong("TimeWillCome", millis); }

    /** {@code MailQuest}: the quest reading the mail starts, -1 for none. */
    public int questId() { return tag.getIntOr("MailQuest", -1); }

    public void setQuestId(int id) { tag.putInt("MailQuest", id); }

    /** A copy of {@code MailItems} ({@code [{Slot, <item>}]}). */
    public ListTag items() { return tag.getListOrEmpty("MailItems").copy(); }

    public void setItems(ListTag items) { tag.put("MailItems", items.copy()); }

    public int money() { return tag.getIntOr("Money", 0); }

    public void setMoney(int money) { tag.putInt("Money", Math.max(0, money)); }

    public int donat() { return tag.getIntOr("Donat", 0); }

    public void setDonat(int donat) { tag.putInt("Donat", Math.max(0, donat)); }

    /** Coins to pay before the items can be taken. */
    public int ransom() { return tag.getIntOr("Ransom", 0); }

    public void setRansom(int ransom) { tag.putInt("Ransom", Math.max(0, ransom)); }

    /** 1.12.2 {@code isValid}: a subject, a sender and a non-empty {@code Message}. */
    public boolean isValid() {
        return !subject().isEmpty() && !sender().isEmpty() && !tag.getCompoundOrEmpty("Message").isEmpty();
    }

    /** {@code OutboxId}: set by {@link MailOutbox} while the mail waits there; empty in a mailbox. */
    public String outboxId() { return tag.getStringOr("OutboxId", ""); }

    public void setOutboxId(String id) {
        if (id == null || id.isEmpty()) {
            tag.remove("OutboxId");
        } else {
            tag.putString("OutboxId", id);
        }
    }

    public PlayerMail copy() {
        return new PlayerMail(tag);
    }

    /** A copy of the compound. */
    public CompoundTag save() {
        return tag.copy();
    }
}
