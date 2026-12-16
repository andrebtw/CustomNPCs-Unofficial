package noppes.npcs.roles;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcEntities;
import noppes.npcs.util.LegacyEntityNames;

/**
 * The guard (1.12.2 {@code JobGuard}): attacks the entities it lists. {@code NpcAttackSelector} asks
 * {@link #matches} before the faction check. An entry is {@code entity.<Name>.name} (a 1.12.2 {@code EntityList}
 * name) or an entity type id; the list is kept as written, in the 1.12.2 form {@code GuardTargets:[{Line:...}]}
 * (plain strings are read too). The old flags {@code GuardAttackAnimals}, {@code GuardAttackMobs} (without creepers)
 * and {@code GuardAttackCreepers} become entries at load: 1.12.2's {@code isAssignableFrom} test was reversed and
 * added nothing, the port lists the entity types of the {@code CREATURE} / {@code MONSTER} categories.
 */
public final class JobGuard extends JobInterface {

    private static final String PREFIX = "entity.";
    private static final String SUFFIX = ".name";

    private final List<String> targets = new ArrayList<>();
    private Set<Identifier> ids = Set.of();

    public JobGuard(EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public JobType type() {
        return JobType.GUARD;
    }

    /** The entries as written. */
    public List<String> targets() {
        return List.copyOf(targets);
    }

    /** True when {@code entity} is listed; never a player or a CustomNPCs NPC. */
    public boolean matches(LivingEntity entity) {
        return !(entity instanceof Player) && !(entity instanceof EntityCustomNpc)
                && ids.contains(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }

    @Override
    public void load(ValueInput in) {
        CompoundTag root = root(in);
        targets.clear();
        for (Tag tag : root.getListOrEmpty("GuardTargets")) {
            if (tag instanceof CompoundTag line) {
                targets.add(line.getStringOr("Line", ""));
            } else if (tag instanceof StringTag text) {
                targets.add(text.value());
            }
        }
        boolean animals = root.getBooleanOr("GuardAttackAnimals", false);
        boolean mobs = root.getBooleanOr("GuardAttackMobs", false);
        boolean creepers = root.getBooleanOr("GuardAttackCreepers", false);
        if (animals || mobs || creepers) {
            for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
                if (type == NpcEntities.CUSTOM_NPC.get() || type == EntityType.PLAYER) {
                    continue;
                }
                MobCategory category = type.getCategory();
                boolean wanted = animals && category == MobCategory.CREATURE
                        || mobs && category == MobCategory.MONSTER && type != EntityType.CREEPER
                        || creepers && type == EntityType.CREEPER;
                String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
                if (wanted && !targets.contains(id)) {
                    targets.add(id);
                }
            }
        }
        Set<Identifier> resolved = new HashSet<>();
        for (String entry : targets) {
            Identifier id = entry.startsWith(PREFIX) && entry.endsWith(SUFFIX) && entry.length() > PREFIX.length() + SUFFIX.length()
                    ? LegacyEntityNames.idFor(entry.substring(PREFIX.length(), entry.length() - SUFFIX.length())).orElse(null)
                    : Identifier.tryParse(entry);
            if (id != null) {
                resolved.add(id);
            }
        }
        ids = resolved;
    }

    @Override
    public void save(ValueOutput out) {
        ListTag list = new ListTag();
        for (String target : targets) {
            CompoundTag line = new CompoundTag();
            line.putString("Line", target);
            list.add(line);
        }
        CompoundTag tag = new CompoundTag();
        tag.put("GuardTargets", list);
        out.store(ROOT, tag);
    }
}
