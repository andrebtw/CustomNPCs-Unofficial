package noppes.npcs.blocks.tiles;

import com.mojang.serialization.MapCodec;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import noppes.npcs.CustomNpcs;
import noppes.npcs.availability.Availability;
import noppes.npcs.blocks.BlockNpcRedstone;
import noppes.npcs.registry.NpcBlocks;

/**
 * Block entity of the redstone block (1.12.2 {@code TileRedstoneBlock}). Keys {@code BlockOnRange} (12),
 * {@code BlockOffRange} (20), {@code BlockIsDetailed}, {@code BlockOnRangeX|Y|Z}, {@code BlockOffRangeX|Y|Z},
 * {@code BlockActivated}, and the availability keys at the root of the same compound (1.12.2
 * {@code availability.save(compound)}); root keys this class does not know are kept as they were read.
 *
 * <p>Every {@link #CHECK_TICKS} ticks (twice that when the on-range exceeds 10): with frozen NPCs it turns off; off to
 * on when a player meeting the availability is inside the on-range box (the block box grown by the range or the
 * per-axis ranges); on to off when none is left inside the off-range box.
 */
public class TileRedstoneBlock extends BlockEntity {

    /** Ticks between two checks (1.12.2 {@code ticks = 10}, 20 for an on-range above 10). */
    static final int CHECK_TICKS = 10;

    /** Keys the entity writes itself or the game writes around it: never part of the kept root keys. */
    private static final Set<String> OWN_KEYS = Set.of("BlockOnRange", "BlockOffRange", "BlockIsDetailed",
            "BlockOnRangeX", "BlockOnRangeY", "BlockOnRangeZ", "BlockOffRangeX", "BlockOffRangeY", "BlockOffRangeZ",
            "BlockActivated", "id", "x", "y", "z", "components", "neoforge:attachments", "NeoForgeData");

    private static final MapCodec<CompoundTag> ROOT = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    private Availability availability = Availability.load(new CompoundTag());
    private CompoundTag keptKeys = new CompoundTag();
    private boolean activated;
    private boolean detailed;
    private int onRange = 12;
    private int offRange = 20;
    private int[] onAxes = {12, 12, 12};
    private int[] offAxes = {20, 20, 20};
    private int ticks = CHECK_TICKS;

    public TileRedstoneBlock(BlockPos pos, BlockState state) {
        super(NpcBlocks.REDSTONE_BE.get(), pos, state);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        onRange = input.getIntOr("BlockOnRange", 12);
        offRange = input.getIntOr("BlockOffRange", 20);
        detailed = input.getBooleanOr("BlockIsDetailed", false);
        onAxes = new int[] {input.getIntOr("BlockOnRangeX", 12), input.getIntOr("BlockOnRangeY", 12),
                input.getIntOr("BlockOnRangeZ", 12)};
        offAxes = new int[] {input.getIntOr("BlockOffRangeX", 20), input.getIntOr("BlockOffRangeY", 20),
                input.getIntOr("BlockOffRangeZ", 20)};
        activated = input.getBooleanOr("BlockActivated", false);
        CompoundTag root = input.read(ROOT).orElseGet(CompoundTag::new);
        availability = Availability.load(root);
        keptKeys = root.copy();
        OWN_KEYS.forEach(keptKeys::remove);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!keptKeys.isEmpty()) {
            output.store(ROOT, keptKeys.copy());
        }
        output.putInt("BlockOnRange", onRange);
        output.putInt("BlockOffRange", offRange);
        output.putBoolean("BlockActivated", activated);
        output.putBoolean("BlockIsDetailed", detailed);
        output.putInt("BlockOnRangeX", onAxes[0]);
        output.putInt("BlockOnRangeY", onAxes[1]);
        output.putInt("BlockOnRangeZ", onAxes[2]);
        output.putInt("BlockOffRangeX", offAxes[0]);
        output.putInt("BlockOffRangeY", offAxes[1]);
        output.putInt("BlockOffRangeZ", offAxes[2]);
    }

    private boolean anyAvailable(Level level, BlockPos pos, int[] axes) {
        AABB box = new AABB(pos).inflate(axes[0], axes[1], axes[2]);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, box)) {
            if (availability.isAvailable(player)) {
                return true;
            }
        }
        return false;
    }

    private void setActive(Level level, BlockPos pos, BlockState state, boolean on) {
        activated = on;
        setChanged();
        BlockState next = state.setValue(BlockNpcRedstone.ACTIVE, on);
        level.setBlock(pos, next, 3);
        BlockNpcRedstone.updateNeighboursAround(level, pos, next.getBlock());
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TileRedstoneBlock tile) {
        if (--tile.ticks > 0) {
            return;
        }
        tile.ticks = tile.onRange > 10 ? 2 * CHECK_TICKS : CHECK_TICKS;
        boolean on = state.getValue(BlockNpcRedstone.ACTIVE);
        if (CustomNpcs.freezeNpcs) {
            if (on || tile.activated) {
                tile.setActive(level, pos, state, false);
            }
            return;
        }
        if (on != tile.activated) {
            // Loaded data (or /data merge) set the flag: the block state follows it.
            tile.setActive(level, pos, state, tile.activated);
            on = tile.activated;
        }
        if (!on) {
            int[] axes = tile.detailed ? tile.onAxes : new int[] {tile.onRange, tile.onRange, tile.onRange};
            if (tile.anyAvailable(level, pos, axes)) {
                tile.setActive(level, pos, state, true);
            }
        } else {
            int[] axes = tile.detailed ? tile.offAxes : new int[] {tile.offRange, tile.offRange, tile.offRange};
            if (!tile.anyAvailable(level, pos, axes)) {
                tile.setActive(level, pos, state, false);
            }
        }
    }
}
