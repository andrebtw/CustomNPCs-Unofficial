package noppes.npcs.roles.data;

import net.minecraft.nbt.CompoundTag;

/**
 * One healer effect (1.12.2 {@code HealerSettings}). Keys: {@code PotionID} (the 1.12.2 potion id), {@code Distance},
 * {@code Speed} (ticks between two doses), {@code Time} (ticks the effect lasts), {@code Amplifier}, {@code Type}
 * (byte: 0 friends, 1 enemies, 2 all), {@code OnHimself}, {@code PossibleOnMobs}, {@code IsMassive}.
 */
public final class HealerSettings {

    public boolean onHimself = false;
    public boolean possibleOnMobs = true;
    public boolean isMassive = true;
    public int id;
    public int range;
    public int speed;
    public int time = 100;
    public int amplifier;
    public byte type;

    public HealerSettings(int id, int range, int speed, int amplifier, byte type) {
        this.id = id;
        this.range = range;
        this.speed = speed;
        this.amplifier = amplifier;
        this.type = type;
    }

    /** Reads one entry; as 1.12.2, an absent number or flag is 0 or false. */
    public static HealerSettings load(CompoundTag tag) {
        HealerSettings settings = new HealerSettings(tag.getIntOr("PotionID", 0), tag.getIntOr("Distance", 0),
                tag.getIntOr("Speed", 0), tag.getIntOr("Amplifier", 0), tag.getByteOr("Type", (byte) 0));
        settings.onHimself = tag.getBooleanOr("OnHimself", false);
        settings.possibleOnMobs = tag.getBooleanOr("PossibleOnMobs", false);
        settings.isMassive = tag.getBooleanOr("IsMassive", false);
        settings.time = tag.getIntOr("Time", 0);
        return settings;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("OnHimself", onHimself);
        tag.putBoolean("PossibleOnMobs", possibleOnMobs);
        tag.putBoolean("IsMassive", isMassive);
        tag.putByte("Type", type);
        tag.putInt("PotionID", id);
        tag.putInt("Distance", range);
        tag.putInt("Speed", speed);
        tag.putInt("Time", time);
        tag.putInt("Amplifier", amplifier);
        return tag;
    }
}
