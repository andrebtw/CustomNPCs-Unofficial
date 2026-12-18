package noppes.npcs.roles;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * The farmer (1.12.2 {@code JobFarmer}). Keys: {@code JobChestMode} (0 discard, 1 chest, 2 drop; default 1),
 * {@code JobHolding} (the carried item stack) and {@code Range} (2..32, default 16).
 *
 * <p>Every {@link #SCAN_INTERVAL} ticks (the first one 100 ticks after load) the blocks within {@code Range} are
 * scanned on the server thread (1.12.2 queued an asynchronous scan): crops and attached stems are tracked and the
 * nearest chest is remembered (1.12.2 never remembered a first chest, so chest mode always dropped). Every 100 ticks
 * the first tracked block that is ripe (a crop at its maximum age, or a stem with a fruit beside it) becomes the
 * target; the NPC walks to it (it is put beside it after 400 ticks), swings and harvests: a crop is set to age 0 and
 * the NPC holds the first of its loot stacks that is not the seed (else the seed); a stem's fruit block is removed and
 * held. The NPC holds one harvest at a time and takes the next only after it delivered the held item: mode 0 discards
 * it, 2 drops it at the NPC, 1 walks to the chest and merges it in (dropping what does not fit, or all of it when
 * there is no chest). While it has a target or carries, the NPC does not walk home ({@link #blocksReturnHome()};
 * 1.12.2 overwrote the saved {@code ReturnToStart}) and shows the held item in its main hand.
 *
 * <p>The work runs in {@link #aiShouldExecute()} as in 1.12.2; 1.21 asks every second tick, so the counters count
 * the ticks that passed.
 */
public final class JobFarmer extends JobInterface {

    public static final int MIN_RANGE = 2;
    public static final int MAX_RANGE = 32;
    public static final int SCAN_INTERVAL = 1200;
    private static final int FIRST_SCAN_DELAY = 100;
    private static final int WORK_INTERVAL = 100;
    /** Ticks of walking after which the NPC gives up and is put at (or acts from) where it wanted to go. */
    private static final int WALK_LIMIT = 400;

    private int chestMode = 1;
    private int range = 16;
    private ItemStack holding = ItemStack.EMPTY;

    private final List<BlockPos> tracked = new ArrayList<>();
    @Nullable
    private BlockPos chest;
    @Nullable
    private BlockPos ripe;
    private boolean scanned;
    private int scanTicks = SCAN_INTERVAL - FIRST_SCAN_DELAY;
    private int workTicks;
    private int walkTicks;
    private int lastTick = -1;

    public JobFarmer(EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public JobType type() {
        return JobType.FARMER;
    }

    /** The carried item; empty when nothing is carried. */
    public ItemStack holding() {
        return holding;
    }

    /** True while the NPC walks to a ripe block or carries a harvest. */
    public boolean isPlucking() {
        return ripe != null || !holding.isEmpty();
    }

    @Override
    public boolean blocksReturnHome() {
        return isPlucking();
    }

    @Override
    public ItemStack heldItem() {
        return holding;
    }

    /** 1.12.2 {@code getMutexBits}: {@code AiMutex.PATHING}. */
    @Override
    public EnumSet<Goal.Flag> goalFlags() {
        return EnumSet.of(Goal.Flag.MOVE);
    }

    @Override
    public void load(ValueInput in) {
        chestMode = in.getIntOr("JobChestMode", 1);
        setRange(in.getIntOr("Range", 16));
        holding = in.read("JobHolding", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        tracked.clear();
        chest = null;
        ripe = null;
        scanned = false;
        scanTicks = SCAN_INTERVAL - FIRST_SCAN_DELAY;
        workTicks = 0;
        walkTicks = 0;
        lastTick = -1;
        npc.refreshHeldItem();
    }

    @Override
    public void save(ValueOutput out) {
        out.putInt("JobChestMode", chestMode);
        if (!holding.isEmpty()) {
            out.store("JobHolding", ItemStack.CODEC, holding);
        }
        out.putInt("Range", range);
    }

    private void setRange(int value) {
        range = Math.clamp(value, MIN_RANGE, MAX_RANGE);
    }

    private void setHolding(ItemStack stack) {
        holding = stack;
        npc.refreshHeldItem();
    }

    /** Test seam: scan the blocks around the NPC now instead of at the next scan time. */
    public void scanNow() {
        scan();
        scanTicks = 0;
    }

    @Override
    public void reset() {
        ripe = null;
        walkTicks = 0;
    }

    /**
     * Starts the goal every 100 ticks to look for a ripe block, and keeps starting it while there is a target or a
     * harvest to deliver, so the goal (with its MOVE flag) holds the NPC's movement for the whole job.
     */
    @Override
    public boolean aiShouldExecute() {
        if (!(npc.level() instanceof ServerLevel)) {
            return false;
        }
        if (npc.isAttacking()) {
            return false; // stands down while fighting: the goal's MOVE flag would keep the tactic goals off the NPC
        }
        if (isPlucking()) {
            return true;
        }
        int elapsed = elapsed();
        scanTicks += elapsed;
        if (scanTicks > SCAN_INTERVAL) {
            scanNow();
        }
        workTicks += elapsed;
        if (workTicks < WORK_INTERVAL) {
            return false;
        }
        workTicks = 0;
        return true;
    }

    @Override
    public boolean aiContinueExecute() {
        return isPlucking() && !npc.isAttacking();
    }

    /**
     * Delivers what is carried, else walks to the target and harvests it, else picks the first ripe tracked block as
     * the target (tracked blocks that are not ripe are forgotten until the next scan).
     */
    @Override
    public void aiUpdateTask() {
        if (!(npc.level() instanceof ServerLevel level)) {
            return;
        }
        int elapsed = elapsed();
        if (!holding.isEmpty()) {
            deliver(level, elapsed);
            return;
        }
        if (ripe != null) {
            pluck(level, elapsed);
            return;
        }
        var iterator = tracked.iterator();
        while (iterator.hasNext() && ripe == null) {
            BlockPos pos = iterator.next();
            if (isRipe(level, pos)) {
                ripe = pos;
            } else {
                iterator.remove();
            }
        }
        if (ripe != null) {
            npc.getNavigation().stop();
            lookAt(ripe);
        }
    }

    /** Ticks since the last call (1.21 asks every second tick). */
    private int elapsed() {
        int now = npc.tickCount;
        int elapsed = lastTick < 0 ? 1 : Math.max(1, now - lastTick);
        lastTick = now;
        return elapsed;
    }

    private static boolean isRipe(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)
                || state.getBlock() instanceof AttachedStemBlock;
    }

    private void scan() {
        if (!(npc.level() instanceof ServerLevel level)) {
            return;
        }
        scanned = true;
        tracked.clear();
        chest = null;
        double nearest = Double.MAX_VALUE;
        BlockPos centre = npc.blockPosition();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minY = Math.max(level.getMinY(), centre.getY() - range);
        int maxY = Math.min(level.getMaxY(), centre.getY() + range);
        for (int x = centre.getX() - range; x <= centre.getX() + range; x++) {
            for (int z = centre.getZ() - range; z <= centre.getZ() + range; z++) {
                if (!level.hasChunkAt(x, z)) { // never load a chunk for a scan
                    continue;
                }
                for (int y = minY; y <= maxY; y++) {
                    pos.set(x, y, z);
                    Block block = level.getBlockState(pos).getBlock();
                    if (block instanceof CropBlock || block instanceof AttachedStemBlock) {
                        tracked.add(pos.immutable());
                    } else if (block instanceof ChestBlock) {
                        double distance = npc.distanceToSqr(Vec3.atCenterOf(pos));
                        if (distance < nearest) {
                            nearest = distance;
                            chest = pos.immutable();
                        }
                    }
                }
            }
        }
    }

    private void lookAt(BlockPos pos) {
        npc.getLookControl().setLookAt(pos.getX() + 0.5d, pos.getY() + 0.5d, pos.getZ() + 0.5d, 10.0f,
                npc.getMaxHeadXRot());
    }

    /** 1.12.2 {@code nearPosition}: within 1.6 blocks sideways and a body's height up or down. */
    private boolean isNear(BlockPos pos) {
        double dx = npc.getX() - (pos.getX() + 0.5d);
        double dz = npc.getZ() - (pos.getZ() + 0.5d);
        double dy = npc.getY() - pos.getY();
        double height = Math.ceil(npc.getBbHeight() + 1.0d);
        return dx * dx + dz * dz < 2.5d && dy * dy < height * height + 2.5d;
    }

    private void pluck(ServerLevel level, int elapsed) {
        BlockPos pos = ripe;
        npc.getNavigation().moveTo(pos.getX() + 0.5d, pos.getY(), pos.getZ() + 0.5d, 1.0d);
        walkTicks += elapsed;
        if (!isNear(pos) && walkTicks <= WALK_LIMIT) {
            return;
        }
        if (walkTicks > WALK_LIMIT) {
            BlockPos beside = closePos(level, pos);
            npc.teleportTo(beside.getX() + 0.5d, beside.getY(), beside.getZ() + 0.5d);
        }
        ripe = null; // one harvest per target
        npc.getNavigation().stop();
        workTicks = WORK_INTERVAL - 10;
        walkTicks = 0;
        npc.swing(InteractionHand.MAIN_HAND);
        if (!level.hasChunkAt(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            ItemStack seed = state.getCloneItemStack(level, pos, false);
            ItemStack harvest = firstNonSeed(Block.getDrops(state, level, pos, null), seed);
            level.setBlock(pos, crop.getStateForAge(0), Block.UPDATE_ALL);
            setHolding(harvest);
        } else if (state.getBlock() instanceof AttachedStemBlock) {
            BlockPos fruit = pos.relative(state.getValue(AttachedStemBlock.FACING));
            BlockState fruitState = level.getBlockState(fruit);
            if (!fruitState.isAir() && !fruitState.hasBlockEntity() && fruitState.getDestroySpeed(level, fruit) >= 0.0f) {
                ItemStack harvest = new ItemStack(fruitState.getBlock());
                level.removeBlock(fruit, false);
                setHolding(harvest);
            }
        }
    }

    /** The first drop that is not the seed, else the seed (1.21 has no 1.12.2 {@code getCrop}). */
    private static ItemStack firstNonSeed(List<ItemStack> drops, ItemStack seed) {
        for (ItemStack drop : drops) {
            if (!drop.isEmpty() && !drop.is(seed.getItem())) {
                return drop.copy();
            }
        }
        return seed.isEmpty() ? ItemStack.EMPTY : seed.copyWithCount(1);
    }

    /** 1.12.2 {@code getClosePos}: a standing place with two free blocks above, within one block sideways and two up or down. */
    private static BlockPos closePos(ServerLevel level, BlockPos origin) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                for (int y = 2; y >= -2; y--) {
                    BlockPos floor = origin.offset(x, y, z);
                    if (level.hasChunkAt(floor) && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                            && level.getBlockState(floor.above()).getCollisionShape(level, floor.above()).isEmpty()
                            && level.getBlockState(floor.above(2)).getCollisionShape(level, floor.above(2)).isEmpty()) {
                        return floor.above();
                    }
                }
            }
        }
        return origin;
    }

    private void deliver(ServerLevel level, int elapsed) {
        switch (chestMode) {
            case 0 -> setHolding(ItemStack.EMPTY);
            case 2 -> dropHolding(level);
            default -> {
                if (chest == null && !scanned) {
                    scan(); // a reloaded farmer does not know its chest yet
                }
                if (chest == null) {
                    dropHolding(level);
                } else {
                    walkToChest(level, elapsed);
                }
            }
        }
    }

    private void dropHolding(ServerLevel level) {
        ItemStack stack = holding;
        setHolding(ItemStack.EMPTY); // cleared first: a drop never happens twice
        drop(level, stack);
    }

    private void drop(ServerLevel level, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemEntity item = new ItemEntity(level, npc.getX(), npc.getY(), npc.getZ(), stack);
        item.setDefaultPickUpDelay();
        level.addFreshEntity(item);
    }

    private void walkToChest(ServerLevel level, int elapsed) {
        BlockPos pos = chest;
        npc.getNavigation().moveTo(pos.getX() + 0.5d, pos.getY(), pos.getZ() + 0.5d, 1.0d);
        lookAt(pos);
        walkTicks += elapsed;
        if (!isNear(pos) && walkTicks <= WALK_LIMIT) {
            return;
        }
        if (walkTicks <= WALK_LIMIT) {
            npc.swing(InteractionHand.MAIN_HAND);
        }
        npc.getNavigation().stop();
        workTicks = WORK_INTERVAL;
        walkTicks = 0;
        BlockState state = level.hasChunkAt(pos) ? level.getBlockState(pos) : null;
        Container container = state != null && state.getBlock() instanceof ChestBlock block
                ? ChestBlock.getContainer(block, state, level, pos, true) : null;
        if (container == null) {
            chest = null; // gone: the next turn drops what is carried
            return;
        }
        ItemStack rest = holding.copy();
        for (int slot = 0; slot < container.getContainerSize() && !rest.isEmpty(); slot++) {
            ItemStack there = container.getItem(slot);
            if (ItemStack.isSameItemSameComponents(there, rest) && there.getCount() < there.getMaxStackSize()) {
                int moved = Math.min(rest.getCount(), there.getMaxStackSize() - there.getCount());
                there.grow(moved);
                rest.shrink(moved);
            }
        }
        for (int slot = 0; slot < container.getContainerSize() && !rest.isEmpty(); slot++) {
            if (container.getItem(slot).isEmpty()) {
                int moved = Math.min(rest.getCount(), rest.getMaxStackSize());
                container.setItem(slot, rest.copyWithCount(moved));
                rest.shrink(moved);
            }
        }
        container.setChanged();
        setHolding(ItemStack.EMPTY);
        drop(level, rest); // what does not fit
    }
}
