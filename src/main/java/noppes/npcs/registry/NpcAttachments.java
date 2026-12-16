package noppes.npcs.registry;

import java.util.Set;
import java.util.function.Supplier;
import net.neoforged.neoforge.attachment.AttachmentType;
import noppes.npcs.bank.PlayerBankData;
import noppes.npcs.dialog.PlayerDialogData;
import noppes.npcs.faction.PlayerFactionPoints;
import noppes.npcs.mail.PlayerMailData;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.quest.LegacyImportRecord;
import noppes.npcs.quest.PlayerQuestData;
import noppes.npcs.roles.data.PlayerItemGiverData;
import noppes.npcs.transport.PlayerTransportData;

/** Data attachments (replace the 1.12.2 PlayerData capability, piece by piece). */
public final class NpcAttachments {

    public static final Supplier<AttachmentType<PlayerFactionPoints>> FACTION_POINTS =
            NpcRegistries.ATTACHMENT_TYPES.register("faction_points", () -> AttachmentType
                    .builder(PlayerFactionPoints::new)
                    .serialize(PlayerFactionPoints.CODEC)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<PlayerDialogData>> DIALOG_DATA =
            NpcRegistries.ATTACHMENT_TYPES.register("dialog_data", () -> AttachmentType
                    .builder(PlayerDialogData::new)
                    .serialize(PlayerDialogData.CODEC)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<PlayerQuestData>> QUEST_DATA =
            NpcRegistries.ATTACHMENT_TYPES.register("quest_data", () -> AttachmentType
                    .builder(PlayerQuestData::new)
                    .serialize(PlayerQuestData.CODEC)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<PlayerMoney>> PLAYER_MONEY =
            NpcRegistries.ATTACHMENT_TYPES.register("player_money", () -> AttachmentType
                    .builder(PlayerMoney::new)
                    .serialize(PlayerMoney.CODEC)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<PlayerTransportData>> TRANSPORT_DATA =
            NpcRegistries.ATTACHMENT_TYPES.register("transport_data", () -> AttachmentType
                    .builder(PlayerTransportData::new)
                    .serialize(PlayerTransportData.CODEC)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<PlayerBankData>> BANK_DATA =
            NpcRegistries.ATTACHMENT_TYPES.register("bank_data", () -> AttachmentType
                    .builder(PlayerBankData::new)
                    .serialize(PlayerBankData.CODEC)
                    .copyOnDeath()
                    .build());

    public static final Supplier<AttachmentType<PlayerMailData>> MAIL_DATA =
            NpcRegistries.ATTACHMENT_TYPES.register("mail_data", () -> AttachmentType
                    .builder(PlayerMailData::new)
                    .serialize(PlayerMailData.CODEC)
                    .copyOnDeath()
                    .build());

    /** What the player got from item givers (1.12.2 {@code PlayerItemGiverData}): gift times and chained indexes. */
    public static final Supplier<AttachmentType<PlayerItemGiverData>> ITEM_GIVER_DATA =
            NpcRegistries.ATTACHMENT_TYPES.register("item_giver_data", () -> AttachmentType
                    .builder(PlayerItemGiverData::new)
                    .serialize(PlayerItemGiverData.CODEC)
                    .copyOnDeath()
                    .build());

    /**
     * When the player's 1.12.2 {@code playerdata/} files were imported and which sections were handled; absent until a
     * file was found, so a file copied in later is still imported, each section once ({@code LegacyPlayerImport}).
     */
    public static final Supplier<AttachmentType<LegacyImportRecord>> LEGACY_IMPORT =
            NpcRegistries.ATTACHMENT_TYPES.register("legacy_import", () -> AttachmentType
                    .builder(() -> new LegacyImportRecord(0L, Set.of()))
                    .serialize(LegacyImportRecord.CODEC)
                    .copyOnDeath()
                    .build());

    private NpcAttachments() {}

    /** Loads the class so the entries are added before the registers are attached to the bus. */
    public static void init() {}
}
