package noppes.npcs.util;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.Identifier;

/**
 * The 1.12.2 {@code EntityList} names (what {@code entity.<Name>.name} guard entries and clone {@code id} values
 * carry) and the 1.21 entity type each became. The names are the vanilla 1.12.2 {@code EntityList.init()} names
 * ({@code EntityHorse}, {@code PigZombie}, {@code SnowMan}...); the targets are checked against the entity type
 * registry by the {@code legacy_entity_names_all_resolve} GameTest and against the DataFixer's own 1.12 id table
 * ({@code EntityIdFix}) for the entities that table knows.
 */
public final class LegacyEntityNames {

    private static final Map<String, String> IDS = Map.ofEntries(
            Map.entry("AreaEffectCloud", "area_effect_cloud"),
            Map.entry("ArmorStand", "armor_stand"),
            Map.entry("Arrow", "arrow"),
            Map.entry("Bat", "bat"),
            Map.entry("Blaze", "blaze"),
            Map.entry("Boat", "oak_boat"),
            Map.entry("CaveSpider", "cave_spider"),
            Map.entry("Chicken", "chicken"),
            Map.entry("Cow", "cow"),
            Map.entry("Creeper", "creeper"),
            Map.entry("Donkey", "donkey"),
            Map.entry("DragonFireball", "dragon_fireball"),
            Map.entry("ElderGuardian", "elder_guardian"),
            Map.entry("EnderCrystal", "end_crystal"),
            Map.entry("EnderDragon", "ender_dragon"),
            Map.entry("Enderman", "enderman"),
            Map.entry("Endermite", "endermite"),
            Map.entry("EntityHorse", "horse"),
            Map.entry("EvocationFangs", "evoker_fangs"),
            Map.entry("EvocationIllager", "evoker"),
            Map.entry("EyeOfEnderSignal", "eye_of_ender"),
            Map.entry("FallingSand", "falling_block"),
            Map.entry("Fireball", "fireball"),
            Map.entry("FireworksRocketEntity", "firework_rocket"),
            Map.entry("Ghast", "ghast"),
            Map.entry("Giant", "giant"),
            Map.entry("Guardian", "guardian"),
            Map.entry("Horse", "horse"),
            Map.entry("Husk", "husk"),
            Map.entry("IllusionIllager", "illusioner"),
            Map.entry("Item", "item"),
            Map.entry("ItemFrame", "item_frame"),
            Map.entry("LavaSlime", "magma_cube"),
            Map.entry("LeashKnot", "leash_knot"),
            Map.entry("LightningBolt", "lightning_bolt"),
            Map.entry("Llama", "llama"),
            Map.entry("LlamaSpit", "llama_spit"),
            Map.entry("MinecartChest", "chest_minecart"),
            Map.entry("MinecartCommandBlock", "command_block_minecart"),
            Map.entry("MinecartFurnace", "furnace_minecart"),
            Map.entry("MinecartHopper", "hopper_minecart"),
            Map.entry("MinecartRideable", "minecart"),
            Map.entry("MinecartSpawner", "spawner_minecart"),
            Map.entry("MinecartTNT", "tnt_minecart"),
            Map.entry("Mule", "mule"),
            Map.entry("MushroomCow", "mooshroom"),
            Map.entry("Ozelot", "ocelot"),
            Map.entry("Painting", "painting"),
            Map.entry("Parrot", "parrot"),
            Map.entry("Pig", "pig"),
            Map.entry("PigZombie", "zombified_piglin"),
            Map.entry("PolarBear", "polar_bear"),
            Map.entry("PrimedTnt", "tnt"),
            Map.entry("Rabbit", "rabbit"),
            Map.entry("Sheep", "sheep"),
            Map.entry("Shulker", "shulker"),
            Map.entry("ShulkerBullet", "shulker_bullet"),
            Map.entry("Silverfish", "silverfish"),
            Map.entry("Skeleton", "skeleton"),
            Map.entry("SkeletonHorse", "skeleton_horse"),
            Map.entry("Slime", "slime"),
            Map.entry("SmallFireball", "small_fireball"),
            Map.entry("SnowMan", "snow_golem"),
            Map.entry("Snowball", "snowball"),
            Map.entry("SpectralArrow", "spectral_arrow"),
            Map.entry("Spider", "spider"),
            Map.entry("Squid", "squid"),
            Map.entry("Stray", "stray"),
            Map.entry("ThrownEgg", "egg"),
            Map.entry("ThrownEnderpearl", "ender_pearl"),
            Map.entry("ThrownExpBottle", "experience_bottle"),
            Map.entry("ThrownPotion", "splash_potion"),
            Map.entry("Vex", "vex"),
            Map.entry("Villager", "villager"),
            Map.entry("VillagerGolem", "iron_golem"),
            Map.entry("VindicationIllager", "vindicator"),
            Map.entry("Witch", "witch"),
            Map.entry("WitherBoss", "wither"),
            Map.entry("WitherSkeleton", "wither_skeleton"),
            Map.entry("WitherSkull", "wither_skull"),
            Map.entry("Wolf", "wolf"),
            Map.entry("XPOrb", "experience_orb"),
            Map.entry("Zombie", "zombie"),
            Map.entry("ZombieHorse", "zombie_horse"),
            Map.entry("ZombieVillager", "zombie_villager"));

    private LegacyEntityNames() {}

    /** The 1.21 entity type id for a 1.12.2 {@code EntityList} name; empty when the name is unknown. */
    public static Optional<Identifier> idFor(String legacyName) {
        String id = IDS.get(legacyName);
        return id == null ? Optional.empty() : Optional.of(Identifier.withDefaultNamespace(id));
    }

    /** Every 1.12.2 name in the table. */
    public static Set<String> names() {
        return IDS.keySet();
    }
}
