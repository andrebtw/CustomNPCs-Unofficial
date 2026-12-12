package noppes.npcs.transport;

import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * A transport location (1.12.2 {@code TransportLocation}). Keeps its whole compound, so keys this class does not
 * interpret survive a save. Dimension is the 1.12.2 int id.
 */
public final class TransportLocation {

    private final CompoundTag tag;

    /** A new location with the 1.12.2 defaults; the registry assigns its id. */
    public TransportLocation() {
        tag = new CompoundTag();
        tag.putInt("Id", -1);
        tag.putString("Name", "default name");
    }

    public TransportLocation(CompoundTag tag) {
        this.tag = tag.copy();
    }

    public int id() {
        return tag.getIntOr("Id", -1);
    }

    void setId(int id) {
        tag.putInt("Id", id);
    }

    public String name() {
        return tag.getStringOr("Name", "");
    }

    public void setName(String name) {
        tag.putString("Name", name);
    }

    /** 0 normal, 1 default (reachable from everywhere), 2 discovered. */
    public int type() {
        return tag.getIntOr("Type", 0);
    }

    public void setType(int type) {
        tag.putInt("Type", type);
    }

    public boolean isDefault() {
        return type() == 1;
    }

    public int dimension() {
        return tag.getIntOr("Dimension", 0);
    }

    public void setDimension(int dimension) {
        tag.putInt("Dimension", dimension);
    }

    public BlockPos pos() {
        return BlockPos.containing(tag.getDoubleOr("PosX", 0), tag.getDoubleOr("PosY", 0), tag.getDoubleOr("PosZ", 0));
    }

    public void setPos(BlockPos pos) {
        tag.putDouble("PosX", pos.getX());
        tag.putDouble("PosY", pos.getY());
        tag.putDouble("PosZ", pos.getZ());
    }

    public long cost() {
        return tag.getLongOr("Cost", 0L);
    }

    public float yaw() {
        return tag.getFloatOr("PlayerYaw", 0f);
    }

    public float pitch() {
        return tag.getFloatOr("PlayerPitch", 0f);
    }

    /** The NPC this location belongs to (1.12.2 {@code setUniqueId("NpcUUID", ...)}), or null. */
    @Nullable
    public UUID npc() {
        if (!tag.contains("NpcUUIDMost") || !tag.contains("NpcUUIDLeast")) { return null; }
        return new UUID(tag.getLongOr("NpcUUIDMost", 0L), tag.getLongOr("NpcUUIDLeast", 0L));
    }

    /** The 1.12.2 {@code CostInv.NpcMiscInv} entries, still in their legacy item format. */
    public ListTag costItems() {
        return tag.getCompoundOrEmpty("CostInv").getListOrEmpty("NpcMiscInv");
    }

    public void setCost(long cost) {
        tag.putLong("Cost", cost);
    }

    public void setYawPitch(float yaw, float pitch) {
        tag.putFloat("PlayerYaw", yaw);
        tag.putFloat("PlayerPitch", pitch);
    }

    /** Sets the cost items ({@code CostInv.NpcMiscInv}), in the 1.21.11 item format. */
    public void setCostItems(ListTag items) {
        CompoundTag inv = new CompoundTag();
        inv.put("NpcMiscInv", items);
        tag.put("CostInv", inv);
    }

    public CompoundTag save() {
        return tag.copy();
    }

    /** The level for a 1.12.2 dimension id (-1 nether, 0 overworld, 1 end); empty for any other. */
    public static Optional<ResourceKey<Level>> level(int dimension) {
        return switch (dimension) {
            case -1 -> Optional.of(Level.NETHER);
            case 0 -> Optional.of(Level.OVERWORLD);
            case 1 -> Optional.of(Level.END);
            default -> Optional.empty();
        };
    }
}
