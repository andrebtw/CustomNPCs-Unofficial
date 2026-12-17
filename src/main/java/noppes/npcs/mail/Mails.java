package noppes.npcs.mail;

import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import noppes.npcs.CustomNpcs;
import noppes.npcs.dialog.Dialog;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.quest.Quest;
import noppes.npcs.quest.QuestRegistry;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.util.NpcFiles;

/**
 * The server-side mail rules (1.12.2 {@code PlayerMailData.addMail}, {@code ServerTickHandler} and the
 * {@code SPacketPlayerMail*} packets): delivery after a delay, arrival, expiry, reading (with its quest), taking the
 * money, paying the ransom, returning to the sender and deleting. Server thread only. A rule acts only on mail that has
 * arrived (deleting aside), and every payout is checked in full before anything changes. Timings are the 1.12.2
 * defaults (no config file yet). Registered on {@code NeoForge.EVENT_BUS} by {@code CustomNpcs}.
 */
public final class Mails {

    public enum DeleteMode { ONE, READ, ALL }

    /** What {@link #returnToSender} did. */
    public enum ReturnResult { RETURNED, KEPT_SENDER_OFFLINE, DELETED_NO_SENDER, REFUSED }

    /** 1.12.2 {@code MailTimeWhenLettersWillBeReceived}: 120 to 300 seconds. */
    static final int MIN_DELAY_SECONDS = 120;
    static final int MAX_DELAY_SECONDS = 300;

    /** 1.12.2 {@code MailTimeWhenLettersWillBeDeleted}: 30 days after arrival. */
    static final long DELETE_AFTER_MILLIS = 30L * 86_400_000L;

    /** 1.12.2 {@code ServerTickHandler}: mail is checked every 200 ticks. */
    static final int CHECK_TICKS = 200;

    /** Outbox mail older than this is dropped (a constant until the config slice). */
    public static final int OUTBOX_EXPIRE_DAYS = 90;
    static final long OUTBOX_EXPIRE_MILLIS = OUTBOX_EXPIRE_DAYS * 86_400_000L;

    private Mails() {}

    // ---- delivery ----

    /**
     * Sends a copy of the mail, stamped now with a delay of 120-300 seconds: into the mailbox of the player if online,
     * else into the outbox until their next login. The caller sets the sender and {@code SenderUUID}.
     */
    public static void send(MinecraftServer server, UUID to, PlayerMail mail, RandomSource random) {
        PlayerMail copy = mail.copy();
        copy.setReceivedAt(System.currentTimeMillis());
        copy.setDelay(1000L * (MIN_DELAY_SECONDS + random.nextInt(MAX_DELAY_SECONDS - MIN_DELAY_SECONDS + 1)));
        ServerPlayer online = server.getPlayerList().getPlayer(to);
        if (online != null) {
            mailbox(online).add(copy);
        } else {
            MailOutbox.get(server).add(to, copy);
        }
    }

    /** The delay has passed; a creative player gets mail at once (1.12.2 zeroed the delay for them). */
    public static boolean arrived(PlayerMail mail, long now, boolean creative) {
        return creative || now - mail.receivedAt() >= mail.delay();
    }

    /** The hook for a shown dialog (stage 3/4): sends its {@code DialogMail} if valid (1.12.2 {@code isValid}). */
    public static void sendDialogMail(ServerPlayer player, Dialog dialog) {
        sendIfValid(player, new PlayerMail(dialog.save().getCompoundOrEmpty("DialogMail")));
    }

    /** At a quest's turn-in: sends its {@code QuestMail} if valid. */
    public static void sendQuestMail(ServerPlayer player, Quest quest) {
        sendIfValid(player, new PlayerMail(quest.save().getCompoundOrEmpty("QuestMail")));
    }

    private static void sendIfValid(ServerPlayer player, PlayerMail mail) {
        if (mail.isValid()) {
            send(player.level().getServer(), player.getUUID(), mail, player.getRandom());
        }
    }

    // ---- the reader's actions ----

    /**
     * Marks an arrived, unread mail read, then starts its {@code MailQuest} if it is acceptable; false for a mail that
     * is missing, not arrived or already read (so a quest command reading it again starts nothing).
     */
    public static boolean read(ServerPlayer player, long id) {
        PlayerMail mail = arrivedMail(player, id);
        if (mail == null || mail.read()) {
            return false;
        }
        mail.setRead(true);
        Quest quest = mail.questId() < 0 ? null : QuestRegistry.get(player.level().getServer()).get(mail.questId());
        if (quest != null) {
            PlayerQuests.start(player, quest, false);
        }
        return true;
    }

    /**
     * Moves the mail's {@code Money} and {@code Donat} into the player's balances: refused (nothing changes) when there
     * is none or either balance would pass the maximum; the mail's amounts are zeroed before the credit.
     */
    public static boolean takeMoney(ServerPlayer player, long id) {
        PlayerMail mail = arrivedMail(player, id);
        if (mail == null || (mail.money() <= 0 && mail.donat() <= 0)) {
            return false;
        }
        PlayerMoney money = PlayerMoney.of(player);
        // a negative amount (a malformed imported mail) is never taken from the reader
        long coins = Math.max(0, mail.money());
        long donat = Math.max(0, mail.donat());
        if (money.coins() + coins > PlayerMoney.MAX || money.donat() + donat > PlayerMoney.MAX) {
            return false;
        }
        mail.setMoney(0);
        mail.setDonat(0);
        mail.setReturned(true);
        money.addCoins(coins);
        money.addDonat(donat);
        return true;
    }

    /** Pays the mail's {@code Ransom} in coins (free for a creative player); the coins go before the ransom clears. */
    public static boolean payRansom(ServerPlayer player, long id) {
        PlayerMail mail = arrivedMail(player, id);
        if (mail == null || mail.ransom() <= 0) {
            return false;
        }
        if (!player.isCreative() && !PlayerMoney.of(player).addCoins(-mail.ransom())) {
            return false;
        }
        mail.setRansom(0);
        mail.setReturned(true);
        return true;
    }

    /** The items can be taken once no ransom is left. */
    public static boolean canTakeItems(PlayerMail mail) {
        return mail.ransom() == 0;
    }

    /**
     * Sends an arrived mail back to its sender, unread, its sender suffixed {@code mailbox.returned}, its ransom
     * cleared. Never looks a name up in the server's name cache (that can block on a Mojang request):
     * <ul>
     * <li>with a {@code SenderUUID}: online or with a player file, the mail goes to them (offline through the outbox);
     * a UUID no player has is deleted and the reader told ({@code mailbox.error.return.player}, as 1.12.2);</li>
     * <li>without one (1.12.2, quest and dialog mail): an online player whose name is the sender name, ignoring case,
     * gets it; otherwise it stays unchanged with the reader, who is told ({@code mailbox.error.return.offline}).</li>
     * </ul>
     * Refused for a mail missing, not arrived, or already returned, its money taken or ransom paid (1.12.2 hid the
     * button).
     */
    public static ReturnResult returnToSender(ServerPlayer player, long id) {
        PlayerMail mail = arrivedMail(player, id);
        if (mail == null || mail.returned()) {
            return ReturnResult.REFUSED;
        }
        MinecraftServer server = player.level().getServer();
        UUID sender = mail.senderUuid();
        if (sender == null) {
            ServerPlayer online = server.getPlayerList().getPlayers().stream()
                    .filter(p -> p.getScoreboardName().equalsIgnoreCase(mail.sender()))
                    .findFirst().orElse(null);
            if (online == null || mail.sender().isEmpty()) {
                player.sendSystemMessage(Component.translatable("mailbox.error.return.offline", mail.sender()));
                return ReturnResult.KEPT_SENDER_OFFLINE;
            }
            sender = online.getUUID();
        } else if (!isKnownPlayer(server, sender)) {
            mailbox(player).mails().remove(mail);
            if (!mail.sender().isEmpty()) {
                player.sendSystemMessage(Component.translatable("mailbox.error.return.player", mail.sender()));
            }
            return ReturnResult.DELETED_NO_SENDER;
        }
        mailbox(player).mails().remove(mail);
        PlayerMail back = mail.copy();
        back.setSender(mail.sender() + Language.getInstance().getOrDefault("mailbox.returned"));
        back.setReturned(true);
        back.setRansom(0);
        back.setRead(false);
        send(server, sender, back, player.getRandom());
        return ReturnResult.RETURNED;
    }

    /** Online, or with a player file in {@code playerdata/}. */
    private static boolean isKnownPlayer(MinecraftServer server, UUID uuid) {
        if (server.getPlayerList().getPlayer(uuid) != null) {
            return true;
        }
        return NpcFiles.child(server.getWorldPath(LevelResource.PLAYER_DATA_DIR), uuid + ".dat")
                .map(Files::isRegularFile).orElse(false);
    }

    /** Deletes one mail (by id), every read mail, or all; returns how many went. */
    public static int delete(ServerPlayer player, DeleteMode mode, long id) {
        List<PlayerMail> mails = mailbox(player).mails();
        int before = mails.size();
        switch (mode) {
            case ONE -> mails.removeIf(m -> m.receivedAt() == id);
            case READ -> mails.removeIf(PlayerMail::read);
            case ALL -> mails.clear();
        }
        return before - mails.size();
    }

    // ---- events ----

    /**
     * Moves the player's outbox mail into their mailbox. Registered at {@code LOW} priority, after the 1.12.2 player
     * import ({@code QuestEvents.onLogin}), so delivered mail never stands in for the imported mailbox.
     */
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            deliverWaiting(player);
        }
    }

    /**
     * Every 200 ticks: outbox mail that came while the player was online, mail 30 days past arrival and outbox mail
     * and received ids past the outbox expiry go.
     */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_TICKS != 0) {
            return;
        }
        deliverWaiting(player);
        long now = System.currentTimeMillis();
        PlayerMailData data = player.getExistingDataOrNull(NpcAttachments.MAIL_DATA);
        if (data != null) {
            data.mails().removeIf(m -> now - m.receivedAt() - m.delay() > DELETE_AFTER_MILLIS);
            data.pruneReceived(now - OUTBOX_EXPIRE_MILLIS);
        }
        expireOutbox(player.level().getServer());
    }

    /**
     * Idempotent: each waiting mail whose id the player has not received is copied into the mailbox and its id
     * recorded; the outbox entry stays until the player's file is written ({@link #onSaveToFile}). Each mail arrives
     * now at the latest (its delay raised to the time it waited, as the 1.12.2 import does), so the 30-day deletion
     * counts from the delivery, not from the send.
     */
    private static void deliverWaiting(ServerPlayer player) {
        List<PlayerMail> waiting = MailOutbox.get(player.level().getServer()).waiting(player.getUUID());
        if (waiting.isEmpty()) {
            return;
        }
        PlayerMailData box = mailbox(player);
        long now = System.currentTimeMillis();
        for (PlayerMail mail : waiting) {
            String id = mail.outboxId();
            if (box.hasReceived(id)) {
                continue;
            }
            PlayerMail copy = mail.copy();
            copy.setOutboxId("");
            copy.setDelay(Math.max(copy.delay(), now - copy.receivedAt()));
            box.add(copy);
            box.markReceived(id, now);
        }
    }

    /**
     * {@code PlayerEvent.SaveToFile} fires after {@code PlayerDataStorage.save} has replaced the player's file, so the
     * received ids are on disk: the outbox drops those mails. A crash before the level save leaves the entries, which
     * the ids in the file then skip.
     */
    public static void onSaveToFile(PlayerEvent.SaveToFile event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        PlayerMailData data = player.getExistingDataOrNull(NpcAttachments.MAIL_DATA);
        if (data == null || data.received().isEmpty()) {
            return;
        }
        Set<String> ids = new HashSet<>();
        data.received().forEach(r -> ids.add(r.id()));
        MailOutbox.get(player.level().getServer()).confirm(player.getUUID(), ids);
    }

    /** Drops outbox mail past {@link #OUTBOX_EXPIRE_DAYS}, one log line each (the player UUID, sender, money, items). */
    public static void expireOutbox(MinecraftServer server) {
        for (MailOutbox.Expired expired : MailOutbox.get(server).expire(System.currentTimeMillis())) {
            PlayerMail mail = expired.mail();
            CustomNpcs.LOGGER.info("Mail outbox: dropped mail for player {} from \"{}\" ({} coins, {} item stack(s)), "
                    + "sent more than {} days ago", expired.player(), mail.sender(), mail.money(), mail.items().size(),
                    OUTBOX_EXPIRE_DAYS);
        }
    }

    // ---- helpers ----

    private static PlayerMailData mailbox(ServerPlayer player) {
        return player.getData(NpcAttachments.MAIL_DATA);
    }

    @Nullable
    private static PlayerMail arrivedMail(ServerPlayer player, long id) {
        PlayerMail mail = mailbox(player).get(id);
        return mail != null && arrived(mail, System.currentTimeMillis(), player.isCreative()) ? mail : null;
    }
}
