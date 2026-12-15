package noppes.npcs.blocks.tiles;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import noppes.npcs.availability.Availability;
import noppes.npcs.blocks.BlockBorder;
import noppes.npcs.registry.NpcBlocks;

/**
 * Block entity of the border block (1.12.2 {@code TileBorder}). Keys {@code BorderAvailability} (an availability
 * compound), {@code BorderRotation}, {@code BorderHeight} (10), {@code BorderMessage}
 * ({@code availability.areaNotAvailable}; empty means no message) and {@code Bordercreative}.
 *
 * <p>Every tick, each player and each player-thrown ender pearl in the column from the block up {@code height + 1}
 * blocks is checked: a creative player passes unless {@link #creative}; a player who meets the availability passes;
 * otherwise the player is moved in front of the border ({@link #pushTarget}) and told the message, and a pearl of
 * such a player is discarded. The rotation is the block state's; a {@code BorderRotation} that is loaded (for example
 * by {@code /data merge}) is applied to the state on the next tick.
 */
public class TileBorder extends BlockEntity {

    private Availability availability = Availability.load(new CompoundTag());
    private boolean creative;
    private int height = 10;
    private String message = "availability.areaNotAvailable";
    /** A rotation read from data that the block state has not taken yet. */
    private Integer loadedRotation;

    public TileBorder(BlockPos pos, BlockState state) {
        super(NpcBlocks.BORDER_BE.get(), pos, state);
    }

    /** Takes over the settings of another border (availability, height, message, creative), not the rotation. */
    public void copySettingsFrom(TileBorder other) {
        availability = Availability.load(other.availability.save().copy());
        height = other.height;
        message = other.message;
        creative = other.creative;
        setChanged();
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        availability = Availability.load(input.read("BorderAvailability", CompoundTag.CODEC).orElseGet(CompoundTag::new));
        height = input.getIntOr("BorderHeight", 10);
        message = input.getStringOr("BorderMessage", "availability.areaNotAvailable");
        creative = input.getBooleanOr("Bordercreative", false);
        loadedRotation = input.getInt("BorderRotation").orElse(null);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.store("BorderAvailability", CompoundTag.CODEC, availability.save().copy());
        output.putInt("BorderRotation", getBlockState().getValue(BlockBorder.ROTATION));
        output.putInt("BorderHeight", height);
        output.putString("BorderMessage", message);
        output.putBoolean("Bordercreative", creative);
    }

    /**
     * Where a turned-back player lands: the centre of the block in front of the border (rotation 0 north, 1 east,
     * 2 south, 3 west) at {@code startY}, climbing while that block or the one above is not air, until the height
     * is reached.
     */
    public static BlockPos pushTarget(Level level, BlockPos border, int rotation, int startY, int height) {
        BlockPos target = new BlockPos(border.getX(), startY, border.getZ());
        target = switch (rotation) {
            case 0 -> target.north();
            case 1 -> target.east();
            case 2 -> target.south();
            case 3 -> target.west();
            default -> target;
        };
        int climbed = startY - border.getY();
        while (climbed < height && (!level.getBlockState(target).isAir() || !level.getBlockState(target.above()).isAir())) {
            target = target.above();
            climbed++;
        }
        return target;
    }

    private boolean passes(ServerPlayer player) {
        return player.isCreative() && !creative || availability.isAvailable(player);
    }

    /** Turns the player back when they fail the border; true when they were moved. */
    private boolean checkPlayer(Level level, BlockPos pos, BlockState state, ServerPlayer player, int startY) {
        if (passes(player)) {
            return false;
        }
        player.stopRiding();
        BlockPos target = pushTarget(level, pos, state.getValue(BlockBorder.ROTATION), startY, height);
        player.teleportTo(target.getX() + 0.5d, target.getY(), target.getZ() + 0.5d);
        if (!message.isEmpty()) {
            player.displayClientMessage(Component.translatable(message), true);
        }
        return true;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TileBorder tile) {
        if (tile.loadedRotation != null) {
            int rotation = Math.floorMod(tile.loadedRotation, 4);
            tile.loadedRotation = null;
            if (rotation != state.getValue(BlockBorder.ROTATION)) {
                state = state.setValue(BlockBorder.ROTATION, rotation);
                level.setBlock(pos, state, 3);
            }
        }
        AABB column = new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + tile.height + 1,
                pos.getZ() + 1);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, column)) {
            tile.checkPlayer(level, pos, state, player, Mth.floor(player.getY() + 0.5d));
        }
        for (ThrownEnderpearl pearl : level.getEntitiesOfClass(ThrownEnderpearl.class, column)) {
            if (pearl.getOwner() instanceof ServerPlayer owner) {
                // An owner in another level is not moved to coordinates of this one; only the pearl goes.
                boolean sameLevel = owner.level() == level;
                if (sameLevel ? tile.checkPlayer(level, pos, state, owner, Mth.floor(pearl.getY() + 0.5d))
                        : !tile.passes(owner)) {
                    pearl.discard();
                }
            }
        }
    }
}
