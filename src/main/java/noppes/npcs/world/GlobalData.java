package noppes.npcs.world;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * World-wide counters (1.12.2 {@code GlobalDataController}, its {@code global.dat}). Saved on the overworld as
 * {@code customnpcs_global}: {@code {itemGiverId: int}}, the last item giver id handed out.
 */
public final class GlobalData extends SavedData {

    public static final Codec<GlobalData> CODEC = CompoundTag.CODEC.xmap(GlobalData::fromTag, GlobalData::toTag);
    public static final SavedDataType<GlobalData> TYPE = new SavedDataType<>("customnpcs_global", GlobalData::new, CODEC);

    private int itemGiverId;

    public static GlobalData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    /** The next item giver id (1.12.2 {@code incrementItemGiverId}): the first is 1. */
    public int nextItemGiverId() {
        itemGiverId++;
        setDirty();
        return itemGiverId;
    }

    /** Raises the last handed-out id to {@code id} (the 1.12.2 {@code global.dat} import); never lowers it. */
    public void raiseTo(int id) {
        if (id > itemGiverId) {
            itemGiverId = id;
            setDirty();
        }
    }

    private static GlobalData fromTag(CompoundTag tag) {
        GlobalData data = new GlobalData();
        data.itemGiverId = tag.getIntOr("itemGiverId", 0);
        return data;
    }

    private static CompoundTag toTag(GlobalData data) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("itemGiverId", data.itemGiverId);
        return tag;
    }
}
