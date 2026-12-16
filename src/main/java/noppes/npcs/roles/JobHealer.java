package noppes.npcs.roles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.faction.Faction;
import noppes.npcs.faction.FactionChecks;
import noppes.npcs.roles.data.HealerSettings;
import noppes.npcs.util.LegacyPotions;

/**
 * The healer (1.12.2 {@code JobHealer}): every {@code Speed} ticks (the first dose at once) each effect goes to the living entities within
 * {@code Distance} (half of it vertically) that its {@code Type} allows. Keys: {@code HealerData} (a list of
 * {@link HealerSettings}); the old form {@code HealerRange}, {@code HealerSpeed} (at least 10), {@code HealerType} and
 * {@code BeaconEffects[{Slot: potion id, Integer: amplifier}]} is read as one effect per beacon slot. An effect with
 * an unknown potion id is kept and does nothing.
 *
 * <p>1.12.2 tested {@code ticksAlive % Speed < 3}, which fired on up to three consecutive ticks of a period (only
 * refreshing the same effect) and, with vanilla asking the goal every other tick, depended on the entity id; the port
 * counts {@code Speed} ticks from the last dose.
 */
public final class JobHealer extends JobInterface {

    private Map<Integer, HealerSettings> effects = new LinkedHashMap<>();
    /** Effects due this tick, set by {@link #aiShouldExecute()}. */
    private final List<HealerSettings> due = new ArrayList<>();
    /** The NPC tick each effect is next due at. The goal selector asks only every other tick, so no modulo test. */
    private final Map<Integer, Integer> nextDose = new HashMap<>();

    public JobHealer(EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public JobType type() {
        return JobType.HEALER;
    }

    /** The effects by 1.12.2 potion id. */
    public Map<Integer, HealerSettings> effects() {
        return Collections.unmodifiableMap(effects);
    }

    /** The effects the root compound describes, in either form. */
    public static Map<Integer, HealerSettings> loadEffects(CompoundTag root) {
        Map<Integer, HealerSettings> result = new LinkedHashMap<>();
        if (root.get("HealerData") instanceof ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                HealerSettings settings = HealerSettings.load(list.getCompoundOrEmpty(i));
                result.put(settings.id, settings);
            }
        } else if (root.contains("HealerRange")) {
            int range = root.getIntOr("HealerRange", 0);
            int speed = Math.max(root.getIntOr("HealerSpeed", 0), 10);
            byte type = root.getByteOr("HealerType", (byte) 0);
            for (Object entry : root.getListOrEmpty("BeaconEffects")) {
                if (entry instanceof CompoundTag slot) {
                    HealerSettings settings = new HealerSettings(slot.getIntOr("Slot", 0), range, speed,
                            slot.getIntOr("Integer", 0), type);
                    result.put(settings.id, settings);
                }
            }
        }
        return result;
    }

    @Override
    public void load(ValueInput in) {
        effects = new LinkedHashMap<>(loadEffects(root(in)));
        nextDose.clear();
    }

    @Override
    public void reset() {
        nextDose.clear();
    }

    @Override
    public void save(ValueOutput out) {
        ListTag list = new ListTag();
        for (HealerSettings settings : effects.values()) {
            list.add(settings.save());
        }
        CompoundTag tag = new CompoundTag();
        tag.put("HealerData", list);
        out.store(ROOT, tag);
    }

    @Override
    public boolean aiShouldExecute() {
        due.clear();
        for (HealerSettings settings : effects.values()) {
            if (npc.tickCount >= nextDose.getOrDefault(settings.id, 0)) {
                nextDose.put(settings.id, npc.tickCount + Math.max(settings.speed, 1));
                due.add(settings);
            }
        }
        return !due.isEmpty();
    }

    /** The dose is given once, when the goal starts; it does not continue. */
    @Override
    public boolean aiContinueExecute() {
        return false;
    }

    @Override
    public void aiStartExecuting() {
        boolean activated = false;
        for (HealerSettings settings : due) {
            Holder<MobEffect> effect = LegacyPotions.byId(settings.id);
            if (effect != null) {
                activated |= give(settings, effect);
            }
        }
        due.clear();
        if (activated) {
            npc.swing(npc.getMainHandItem().isEmpty() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        }
    }

    private boolean give(HealerSettings settings, Holder<MobEffect> effect) {
        double r = settings.range;
        List<LivingEntity> near = new ArrayList<>(npc.level().getEntitiesOfClass(LivingEntity.class,
                npc.getBoundingBox().inflate(r, r / 2.0d, r), LivingEntity::isAlive));
        if (!settings.onHimself) {
            near.remove(npc);
        }
        if (settings.isMassive) {
            boolean given = false;
            for (LivingEntity entity : near) {
                if ((entity instanceof Monster || entity instanceof Animal) && !settings.possibleOnMobs) {
                    continue;
                }
                if (allows(settings, entity)) {
                    entity.addEffect(newEffect(settings, effect));
                    given = true;
                }
            }
            return given;
        }
        near.removeIf(entity -> entity.hasEffect(effect));
        if (near.isEmpty()) {
            return false;
        }
        LivingEntity entity = near.get(npc.getRandom().nextInt(near.size()));
        if (!allows(settings, entity)) {
            return false;
        }
        entity.addEffect(newEffect(settings, effect));
        if (entity != npc) {
            npc.getLookControl().setLookAt(entity, 10.0f, npc.getMaxHeadXRot());
        }
        return true;
    }

    private static MobEffectInstance newEffect(HealerSettings settings, Holder<MobEffect> effect) {
        return new MobEffectInstance(effect, settings.time, settings.amplifier);
    }

    private boolean allows(HealerSettings settings, LivingEntity entity) {
        boolean enemy = isEnemy(entity);
        return settings.type == 2 || settings.type == 0 && !enemy || settings.type == 1 && enemy;
    }

    /** A player the faction is aggressive to, an NPC it is aggressive to, or a monster. */
    private boolean isEnemy(LivingEntity entity) {
        Faction faction = npc.getFaction();
        if (entity instanceof Player player) {
            return faction != null && FactionChecks.isAggressiveToPlayer(faction, player);
        }
        if (entity instanceof EntityCustomNpc other) {
            Faction theirs = other.getFaction();
            return faction != null && theirs != null && faction.isAggressiveToNpc(theirs.id, other.advanced.getAttackFactions());
        }
        return entity instanceof Monster;
    }
}
