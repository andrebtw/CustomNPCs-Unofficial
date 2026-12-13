package noppes.npcs.blocks.tiles;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import noppes.npcs.quest.QuestEvents;
import noppes.npcs.registry.NpcBlocks;

/**
 * Block entity of the location quest block (1.12.2 {@code TileWaypoint}): every 10 ticks, a named waypoint offers its
 * name to every player within its block box grown by {@link #range()} ({@link QuestEvents#findLocation}). Keys
 * {@code LocationName} (written only when not empty), {@code LocationRange} (read as at least 2, default 10) and the
 * script data compound {@code CustomNPCsData} (1.12.2 {@code TileNpcEntity}, kept as it was read).
 */
public class TileWaypoint extends BlockEntity {

    /** Ticks between two checks (1.12.2 {@code ticks = 10}). */
    static final int CHECK_TICKS = 10;

    private String name = "";
    private int range = 10;
    private CompoundTag storedData = new CompoundTag();
    private int ticks = CHECK_TICKS;

    public TileWaypoint(BlockPos pos, BlockState state) {
        super(NpcBlocks.WAYPOINT_BE.get(), pos, state);
    }

    public String name() {
        return name;
    }

    /** The reach of the waypoint in blocks beyond its own box, at least 2. */
    public int range() {
        return range;
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        name = input.getStringOr("LocationName", "");
        range = Math.max(2, input.getIntOr("LocationRange", 10));
        storedData = input.read("CustomNPCsData", CompoundTag.CODEC).orElseGet(CompoundTag::new);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!name.isEmpty()) {
            output.putString("LocationName", name);
        }
        output.putInt("LocationRange", range);
        if (!storedData.isEmpty()) {
            output.store("CustomNPCsData", CompoundTag.CODEC, storedData.copy());
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TileWaypoint tile) {
        if (tile.name.isEmpty() || --tile.ticks > 0) {
            return;
        }
        tile.ticks = CHECK_TICKS;
        AABB box = new AABB(pos).inflate(tile.range);
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, box)) {
            QuestEvents.findLocation(player, tile.name);
        }
    }
}
