package noppes.npcs.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.Comparator;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.entity.NpcSpawner;

/** {@code /noppes npc <name> <create|delete|reset>} (1.12.2 {@code CmdNPC}). */
public final class CmdNpc {

    /** How far from the source an NPC is looked up (1.12.2 inflated the source block by 80). */
    private static final double LOOKUP_RANGE = 80;

    private static final DynamicCommandExceptionType NOT_FOUND =
            new DynamicCommandExceptionType(name -> Component.literal("Npc \"" + name + "\" was not found"));

    /**
     * One word up to the next space, or a quoted name. Unlike Brigadier's {@code string()} an unquoted
     * word may hold any character, so {@code Bob%Smith} (the {@code %} spelling of a space) works.
     */
    private static final ArgumentType<String> NAME = reader -> {
        if (reader.canRead() && StringReader.isQuotedStringStart(reader.peek())) {
            return reader.readQuotedString();
        }
        int start = reader.getCursor();
        while (reader.canRead() && reader.peek() != ' ') {
            reader.skip();
        }
        return reader.getString().substring(start, reader.getCursor());
    };

    private CmdNpc() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("npc")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("name", NAME)
                        .then(Commands.literal("create").executes(c -> create(c.getSource(), name(c))))
                        .then(Commands.literal("delete").executes(c -> delete(c.getSource(), name(c))))
                        .then(Commands.literal("reset").executes(c -> reset(c.getSource(), name(c)))));
    }

    private static String name(CommandContext<CommandSourceStack> context) {
        return context.getArgument("name", String.class);
    }

    /** The NPC's name equals {@code arg} ignoring case, with {@code _} and {@code %} in {@code arg} meaning a space. */
    public static boolean nameMatches(String npcName, String arg) {
        return npcName.equalsIgnoreCase(arg.replace('_', ' ').replace('%', ' '));
    }

    /** The nearest NPC named {@code arg} within 80 blocks of the source, in the source's level. */
    public static EntityCustomNpc find(CommandSourceStack source, String arg) throws CommandSyntaxException {
        Vec3 pos = source.getPosition();
        AABB box = new AABB(BlockPos.containing(pos)).inflate(LOOKUP_RANGE);
        List<EntityCustomNpc> npcs = source.getLevel().getEntitiesOfClass(EntityCustomNpc.class, box,
                npc -> nameMatches(npc.display.getName(), arg));
        return npcs.stream().min(Comparator.comparingDouble(npc -> npc.distanceToSqr(pos)))
                .orElseThrow(() -> NOT_FOUND.create(arg));
    }

    private static int create(CommandSourceStack source, String name) {
        BlockPos ground = BlockPos.containing(source.getPosition()).below();
        EntityCustomNpc npc = NpcSpawner.spawnAt(source.getLevel(), ground, 0f, EntitySpawnReason.COMMAND);
        String shown = name.replace('%', ' ');
        npc.display.setName(shown);
        source.sendSuccess(() -> Component.literal("Created NPC " + shown), false);
        return 1;
    }

    private static int delete(CommandSourceStack source, String name) throws CommandSyntaxException {
        EntityCustomNpc npc = find(source, name);
        String shown = npc.display.getName();
        npc.discard();
        source.sendSuccess(() -> Component.literal("Deleted NPC " + shown), false);
        return 1;
    }

    private static int reset(CommandSourceStack source, String name) throws CommandSyntaxException {
        EntityCustomNpc npc = find(source, name);
        npc.reset();
        source.sendSuccess(() -> Component.literal("Reset NPC " + npc.display.getName()), false);
        return 1;
    }
}
