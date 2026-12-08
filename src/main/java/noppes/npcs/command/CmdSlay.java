package noppes.npcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import noppes.npcs.entity.EntityCustomNpc;

/**
 * {@code /noppes slay <type>.. [range]} (1.12.2 {@code CmdSlay}): discards the matching entities around
 * the source, with no drops and no death event. An unknown type is an error and removes nothing.
 */
public final class CmdSlay {

    /** The keyword types, in suggestion order. */
    static final List<String> KEYWORDS = List.of("all", "mobs", "animals", "items", "xporbs", "npcs");

    static final int DEFAULT_RANGE = 120;

    private static final SimpleCommandExceptionType NO_TYPE =
            new SimpleCommandExceptionType(Component.literal("No type given"));
    private static final DynamicCommandExceptionType UNKNOWN_TYPE =
            new DynamicCommandExceptionType(word -> Component.literal("Unknown type " + word));

    /** The type words (lowercase) and the range around the source block. */
    public record Request(List<String> types, int range) {}

    private CmdSlay() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("slay")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("types", StringArgumentType.greedyString())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(suggestions(),
                                // The argument is greedy: complete only the last word typed.
                                b.createOffset(b.getStart() + b.getRemaining().lastIndexOf(' ') + 1)))
                        .executes(CmdSlay::execute));
    }

    /** Splits on whitespace and lowercases; a last word that is a non-negative int is the range. */
    public static Request parse(String args) throws CommandSyntaxException {
        String trimmed = args.trim();
        List<String> words = new ArrayList<>();
        if (!trimmed.isEmpty()) {
            for (String word : trimmed.split("\\s+")) {
                words.add(word.toLowerCase(Locale.ROOT));
            }
        }
        int range = DEFAULT_RANGE;
        if (!words.isEmpty()) {
            String last = words.get(words.size() - 1);
            if (last.chars().allMatch(c -> c >= '0' && c <= '9')) {
                try {
                    range = Integer.parseInt(last);
                    words.remove(words.size() - 1);
                } catch (NumberFormatException tooBig) {
                    // Not an int: left as a type word, which then fails as an unknown type.
                }
            }
        }
        if (words.isEmpty()) {
            throw NO_TYPE.create();
        }
        return new Request(List.copyOf(words), range);
    }

    private static List<String> suggestions() {
        List<String> all = new ArrayList<>(KEYWORDS);
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (type != noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get() && type.getCategory() != net.minecraft.world.entity.MobCategory.MISC) {
                all.add("minecraft".equals(id.getNamespace()) ? id.getPath() : id.toString());
            }
        }
        return all;
    }

    /** The entity type a word names, as given or under {@code minecraft:}; null if it names none. */
    private static EntityType<?> entityType(String word) {
        Identifier id = Identifier.tryParse(word);
        return id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
    }

    private static int execute(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Request request = parse(StringArgumentType.getString(context, "types"));
        boolean all = false;
        boolean mobs = false;
        boolean animals = false;
        boolean items = false;
        boolean orbs = false;
        boolean npcs = false;
        List<EntityType<?>> types = new ArrayList<>();
        for (String word : request.types()) {
            switch (word) {
                case "all" -> all = true;
                case "mobs" -> mobs = true;
                case "animals" -> animals = true;
                case "items" -> items = true;
                case "xporbs" -> orbs = true;
                case "npcs" -> npcs = true;
                default -> {
                    EntityType<?> type = entityType(word);
                    if (type == null) {
                        throw UNKNOWN_TYPE.create(word);
                    }
                    types.add(type);
                }
            }
        }
        CommandSourceStack source = context.getSource();
        var level = source.getLevel();
        AABB box = new AABB(BlockPos.containing(source.getPosition())).inflate(request.range());
        int count = 0;
        for (Entity entity : level.getEntitiesOfClass(Entity.class, box)) {
            boolean match;
            if (entity instanceof LivingEntity living) {
                if (living instanceof Player
                        || living instanceof TamableAnimal pet && pet.isTame()
                        || living instanceof AbstractHorse horse && horse.isTamed()) {
                    continue;
                }
                if (living instanceof ArmorStand) {
                    // Spared by "all" and every keyword; only an explicit type id removes them.
                    match = types.contains(living.getType());
                } else if (living instanceof EntityCustomNpc) {
                    match = npcs;
                } else {
                    match = all
                            || mobs && living instanceof Enemy
                            || animals && living instanceof Animal && !(living instanceof Horse)
                            || types.contains(living.getType());
                }
            } else if (entity instanceof ItemEntity) {
                match = items;
            } else if (entity instanceof ExperienceOrb) {
                match = orbs;
            } else {
                match = false;
            }
            if (match) {
                entity.discard();
                count++;
            }
        }
        int deleted = count;
        source.sendSuccess(() -> Component.literal(deleted + " entities deleted"), false);
        return deleted;
    }
}
