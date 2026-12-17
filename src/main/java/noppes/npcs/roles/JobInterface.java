package noppes.npcs.roles;

import com.mojang.serialization.MapCodec;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * An NPC job (1.12.2 {@code roles.JobInterface}). The job's keys live on the NPC's root compound, as 1.12.2
 * {@code job.save(compound)} wrote them; the NPC writes {@code NpcJob} itself. The 1.12.2 key {@code Type}, which both
 * the role and the job wrote, is neither read nor written: {@code NpcJob} is the only selector.
 *
 * <p>The AI hooks run through {@code NpcJobGoal} (1.12.2 {@code EntityAIJob}); the life hooks are called by the NPC:
 * {@link #reset()} when it resets, {@link #killed()} when it enters the killed state (not with AIDisabled),
 * {@link #aiDeathExecute} when it dies and {@link #delete()} when it is removed for good.
 */
public abstract class JobInterface {

    /** No job (1.12.2 {@code JobInterface.NONE}): shared, keeps nothing and does nothing. */
    public static final JobInterface NONE = new JobInterface(null) {
        @Override
        public JobType type() {
            return JobType.NONE;
        }

        @Override
        public void load(ValueInput in) {}

        @Override
        public void save(ValueOutput out) {}
    };

    /** The whole root compound, for jobs that read keys by their tag type or keep keys as they were read. */
    protected static final MapCodec<CompoundTag> ROOT = MapCodec.assumeMapUnsafe(CompoundTag.CODEC);

    /** The NPC; null only for {@link #NONE}. */
    public final EntityCustomNpc npc;

    protected JobInterface(@Nullable EntityCustomNpc npc) {
        this.npc = npc;
    }

    public abstract JobType type();

    /** Reads the job's keys from the NPC root compound. */
    public abstract void load(ValueInput in);

    /** Writes the job's keys onto the NPC root compound. */
    public abstract void save(ValueOutput out);

    /** The root compound as read (a copy). */
    protected static CompoundTag root(ValueInput in) {
        return in.read(ROOT).orElseGet(CompoundTag::new);
    }

    public boolean aiShouldExecute() {
        return false;
    }

    /** False ends the goal: it starts again only when {@link #aiShouldExecute()} is true (1.12.2). */
    public boolean aiContinueExecute() {
        return aiShouldExecute();
    }

    public void aiStartExecuting() {}

    public void aiUpdateTask() {}

    /** The job goal stopped (1.12.2 {@code resetTask}). */
    public void stop() {}

    /** The NPC reset (respawn, /noppes reset...), and a new job on the server. */
    public void reset() {}

    /** The NPC entered the killed state. */
    public void killed() {}

    /** The NPC died; {@code attacker} is the entity responsible, if any. */
    public void aiDeathExecute(@Nullable Entity attacker) {}

    /** The NPC is removed for good (killed for good or discarded; not unloaded). */
    public void delete() {}

    /** The job goal's flags (1.12.2 {@code getMutexBits}); none by default. */
    public EnumSet<Goal.Flag> goalFlags() {
        return EnumSet.noneOf(Goal.Flag.class);
    }

    /** The entity this NPC follows as its owner (the follower job's leader); null by default. */
    @Nullable
    public LivingEntity owner() {
        return null;
    }

    /** True while the NPC must not walk home (the farmer while harvesting or carrying). */
    public boolean blocksReturnHome() {
        return false;
    }

    /** An item the job shows in the NPC's main hand (the vanilla slot only; {@code Weapons} is untouched); empty for none. */
    public ItemStack heldItem() {
        return ItemStack.EMPTY;
    }
}
