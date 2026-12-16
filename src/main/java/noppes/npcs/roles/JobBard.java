package noppes.npcs.roles;

import javax.annotation.Nullable;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * The bard (1.12.2 {@code JobBard}). Its music plays only on the client (1.12.2 {@code MusicController}), which comes
 * in stage 4; until then the bard keeps its settings and does nothing (spec goal 11). Keys: {@code BardSong} (a
 * sound id, kept as written), {@code BardStreamer}, {@code BardHasOff}, {@code BardIsRange} and {@code BardRangeData}
 * ({@code [min, max, minX, minY, minZ, maxX, maxY, maxZ]}); older forms: {@code BardRangeData} as a byte array and
 * {@code BardMinRange}/{@code BardMaxRange}.
 */
public final class JobBard extends JobInterface {

    /** The song id; null for none. */
    @Nullable
    private String song;
    private boolean streamer = true;
    private boolean hasOffRange = true;
    private boolean isRange = true;
    private int[] range = {2, 64};
    private int[] minPos = {2, 2, 2};
    private int[] maxPos = {64, 64, 64};

    public JobBard(EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public JobType type() {
        return JobType.BARD;
    }

    @Override
    public void load(ValueInput in) {
        // 1.12.2 loaded into a new job each time: start from its defaults.
        isRange = true;
        range = new int[] {2, 64};
        minPos = new int[] {2, 2, 2};
        maxPos = new int[] {64, 64, 64};
        CompoundTag root = root(in);
        streamer = root.getBooleanOr("BardStreamer", false);
        hasOffRange = root.getBooleanOr("BardHasOff", false);
        song = root.getString("BardSong").orElse(null);
        boolean bytes = root.get("BardRangeData") instanceof ByteArrayTag;
        boolean ints = root.get("BardRangeData") instanceof IntArrayTag;
        if (bytes || ints && root.get("BardIsRange") instanceof ByteTag) {
            isRange = root.getBooleanOr("BardIsRange", false);
            int[] data;
            if (bytes) {
                byte[] raw = root.getByteArray("BardRangeData").orElseGet(() -> new byte[0]);
                data = new int[raw.length];
                for (int i = 0; i < raw.length; i++) {
                    data[i] = (raw[i] <= 0 ? 256 : 0) + raw[i]; // 1.12.2 getIntInByte
                }
            } else {
                data = root.getIntArray("BardRangeData").orElseGet(() -> new int[0]);
            }
            range = data.length > 1 ? new int[] {data[0], data[1]} : new int[] {2, 64};
            // 1.12.2 set maxPos (not minPos) in the else branch, overwritten just below: minPos keeps its default.
            if (data.length > 4) {
                minPos = new int[] {data[2], data[3], data[4]};
            }
            maxPos = data.length > 7 ? new int[] {data[5], data[6], data[7]} : new int[] {range[1], range[1], range[1]};
        } else if (root.get("BardMinRange") instanceof IntTag min && root.get("BardMaxRange") instanceof IntTag max) {
            isRange = true;
            range = new int[] {min.intValue(), max.intValue()};
            minPos = new int[] {range[0], range[0], range[0]};
            maxPos = new int[] {range[1], range[1], range[1]};
        }
    }

    @Override
    public void save(ValueOutput out) {
        out.putBoolean("BardStreamer", streamer);
        out.putBoolean("BardHasOff", hasOffRange);
        if (song != null) {
            out.putString("BardSong", song);
        }
        out.putBoolean("BardIsRange", isRange);
        out.putIntArray("BardRangeData", new int[] {range[0], range[1], minPos[0], minPos[1], minPos[2],
                maxPos[0], maxPos[1], maxPos[2]});
    }
}
