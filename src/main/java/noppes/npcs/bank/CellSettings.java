package noppes.npcs.bank;

import net.minecraft.nbt.CompoundTag;

/**
 * One cell of a bank (1.12.2 {@code Bank.CeilSettings}), over its compound so keys it does not interpret survive.
 * The open and upgrade items are kept raw: they are upgraded to 1.21 items where an item is needed.
 */
public final class CellSettings {

    /** Most slots a cell can hold (1.12.2 clamp). */
    public static final int MAX_SLOTS = 198;

    private final CompoundTag tag;

    public CellSettings(CompoundTag tag) {
        this.tag = tag.copy();
    }

    public int startSlots() {
        return tag.getIntOr("StartCeil", 0);
    }

    /** At most {@link #MAX_SLOTS}; the stored value is untouched. */
    public int maxSlots() {
        return Math.max(0, Math.min(MAX_SLOTS, tag.getIntOr("MaxCeil", 0)));
    }

    /** The item that opens the cell, empty when none. */
    public CompoundTag openItem() {
        return tag.getCompoundOrEmpty("CeilCurrency");
    }

    /** The item that upgrades the cell, empty when none. */
    public CompoundTag upgradeItem() {
        return tag.getCompoundOrEmpty("CeilUpgrade");
    }

    public int openMoney() {
        return tag.getIntOr("CeilCurrencyMoney", 0);
    }

    public int openDonat() {
        return tag.getIntOr("CeilCurrencyDonat", 0);
    }

    public int upgradeMoney() {
        return tag.getIntOr("CeilUpgradeMoney", 0);
    }

    public int upgradeDonat() {
        return tag.getIntOr("CeilUpgradeDonat", 0);
    }

    public boolean free() {
        return tag.getBooleanOr("Free", false);
    }

    CompoundTag save() {
        return tag.copy();
    }
}
