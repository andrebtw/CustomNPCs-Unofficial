package noppes.npcs.bank;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.util.LegacyItems;

/**
 * Bank access, cell opening and cell upgrades on the server (1.12.2 {@code BankData.openToPlayer} and
 * {@code SPacketBankBuy}). Every cost is checked in full before any is taken; creative players pay nothing and skip
 * the previous-cell rule. An upgrade charges the item, coins and donations per slot actually added.
 */
public final class Banks {

    public enum CellResult { DONE, NO_ACCESS, NOT_OWNER, NO_SUCH_CELL, ALREADY_OPEN, PREVIOUS_NOT_DONE, NOT_OPEN, FULL,
        NO_ITEMS, NO_MONEY, NO_DONAT }

    private Banks() {}

    /** Public banks with an access list admit by it (the owner and creative players always); other banks admit all. */
    public static boolean canAccess(ServerPlayer player, Bank bank) {
        if (!bank.isPublic() || player.isCreative() || bank.access().isEmpty() || isOwner(player, bank)) { return true; }
        boolean listed = bank.access().stream().anyMatch(name -> name.equalsIgnoreCase(player.getGameProfile().name()));
        return bank.isWhiteList() == listed;
    }

    /**
     * The live contents a player sees in a bank: the shared contents of a public bank, else the player's own. The
     * caller may change it; it is marked changed here.
     */
    public static BankContents contents(ServerPlayer player, Bank bank) {
        if (bank.isPublic()) {
            BankRegistry registry = BankRegistry.get(player.level().getServer());
            BankContents shared = registry.publicContents(bank.id());
            registry.setDirty();
            return shared;
        }
        PlayerBankData data = player.getData(NpcAttachments.BANK_DATA);
        BankContents own = data.get(bank.id());
        player.setData(NpcAttachments.BANK_DATA, data);
        return own;
    }

    /** The slots a player can use: what is stored, at most the cell's max; 0 for a cell the bank does not define. */
    public static int visibleSlots(Bank bank, BankContents contents, int cell) {
        if (cell < 0 || cell >= bank.cells().size()) { return 0; }
        return Math.min(contents.slots(cell), bank.cells().get(cell).maxSlots());
    }

    public static CellResult openCell(ServerPlayer player, Bank bank, int cell) {
        CellResult refused = refuse(player, bank, cell);
        if (refused != null) { return refused; }
        CellSettings settings = bank.cells().get(cell);
        int start = Math.max(0, Math.min(CellSettings.MAX_SLOTS, settings.startSlots()));
        // 0 slots reads as locked, so such a cell could never stay open and would be charged on every try.
        if (start == 0) { return CellResult.NO_SUCH_CELL; }
        BankContents contents = contents(player, bank);
        if (contents.slots(cell) > 0) { return CellResult.ALREADY_OPEN; }
        boolean pays = !player.isCreative();
        if (pays && cell > 0) {
            CellSettings previous = bank.cells().get(cell - 1);
            if (!previous.free() && contents.slots(cell - 1) < previous.maxSlots()) { return CellResult.PREVIOUS_NOT_DONE; }
        }
        if (pays) {
            CellResult shortfall = charge(player, settings.openItem(), 1, settings.openMoney(), settings.openDonat());
            if (shortfall != null) { return shortfall; }
        }
        contents.setSlots(cell, start);
        return CellResult.DONE;
    }

    public static CellResult upgradeCell(ServerPlayer player, Bank bank, int cell, int slots) {
        CellResult refused = refuse(player, bank, cell);
        if (refused != null) { return refused; }
        CellSettings settings = bank.cells().get(cell);
        BankContents contents = contents(player, bank);
        int current = contents.slots(cell);
        if (current <= 0) { return CellResult.NOT_OPEN; }
        int added = Math.min(slots, settings.maxSlots() - current);
        if (added <= 0) { return CellResult.FULL; }
        if (!player.isCreative()) {
            CellResult shortfall = charge(player, settings.upgradeItem(), added, settings.upgradeMoney(), settings.upgradeDonat());
            if (shortfall != null) { return shortfall; }
        }
        contents.setSlots(cell, current + added);
        return CellResult.DONE;
    }

    /** Access, owner and cell checks shared by open and upgrade; sends the refusal message. Null when none applies. */
    private static CellResult refuse(ServerPlayer player, Bank bank, int cell) {
        if (!canAccess(player, bank)) {
            player.sendSystemMessage(Component.translatable("message.bank.not.access"));
            return CellResult.NO_ACCESS;
        }
        if (bank.isPublic() && !player.isCreative() && !bank.owner().isEmpty() && !isOwner(player, bank)) {
            player.sendSystemMessage(Component.translatable("bank.hover.changed.false"));
            return CellResult.NOT_OWNER;
        }
        if (cell < 0 || cell >= bank.cells().size()) { return CellResult.NO_SUCH_CELL; }
        return null;
    }

    private static boolean isOwner(ServerPlayer player, Bank bank) {
        return bank.owner().equalsIgnoreCase(player.getGameProfile().name());
    }

    /**
     * Checks the item (times {@code times}), coins (times {@code times}) and donations (times {@code times}) in that
     * order and takes all of them only when every one is there. Returns the shortfall, or null once paid.
     */
    private static CellResult charge(ServerPlayer player, CompoundTag itemTag, int times, int money, int donat) {
        PlayerMoney balance = PlayerMoney.of(player);
        ItemStack item = decode(player, itemTag);
        long needItems = (long) item.getCount() * times;
        long needCoins = (long) Math.max(0, money) * times;
        long needDonat = (long) Math.max(0, donat) * times;
        if (!item.isEmpty() && countOf(player, item.getItem()) < needItems) {
            player.sendSystemMessage(Component.translatable("hover.operation.not.items"));
            return CellResult.NO_ITEMS;
        }
        if (balance.coins() < needCoins) {
            player.sendSystemMessage(Component.translatable("hover.operation.not.money"));
            return CellResult.NO_MONEY;
        }
        if (balance.donat() < needDonat) {
            player.sendSystemMessage(Component.translatable("hover.operation.not.donat"));
            return CellResult.NO_DONAT;
        }
        if (!item.isEmpty()) { take(player, item.getItem(), needItems); }
        balance.addCoins(-needCoins);
        balance.addDonat(-needDonat);
        return null;
    }

    /** A cell item as a stack: 1.12.2 compounds ({@code Count}) go through the data fixer, 1.21 ones decode as is. */
    private static ItemStack decode(ServerPlayer player, CompoundTag raw) {
        if (raw.isEmpty()) { return ItemStack.EMPTY; }
        var registries = player.level().registryAccess();
        Optional<CompoundTag> tag = raw.contains("Count") ? new LegacyItems(registries).fix(raw) : Optional.of(raw);
        return tag.flatMap(t -> ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), t).result())
                .orElse(ItemStack.EMPTY);
    }

    /** Counts across the 36 main inventory slots, matching by item. */
    private static long countOf(ServerPlayer player, Item item) {
        Inventory inventory = player.getInventory();
        long have = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) { have += stack.getCount(); }
        }
        return have;
    }

    private static void take(ServerPlayer player, Item item, long amount) {
        Inventory inventory = player.getInventory();
        long left = amount;
        for (int i = 0; i < Inventory.INVENTORY_SIZE && left > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) {
                int taken = (int) Math.min(left, stack.getCount());
                stack.shrink(taken);
                left -= taken;
            }
        }
        inventory.setChanged();
    }
}
