package noppes.npcs.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.entity.NpcSpawner;

/** {@code /noppes npc <name> <create|delete|reset|home|name>} (1.12.2 {@code CmdNPC}). */
public final class CmdNpc {

    /** How far from the source an NPC is looked up (1.12.2 inflated the source block by 80). */
    private static final double LOOKUP_RANGE = 80;

    private static final DynamicCommandExceptionType NOT_FOUND =
            new DynamicCommandExceptionType(name -> Component.literal("Npc \"" + name + "\" was not found"));

    private CmdNpc() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("npc")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("name", NpcNameArgument.npcName())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(suggestions(c.getSource()), b))
                        .then(Commands.literal("create").executes(c -> create(c.getSource(), name(c))))
                        .then(Commands.literal("delete").executes(c -> delete(c.getSource(), name(c))))
                        .then(Commands.literal("reset").executes(c -> reset(c.getSource(), name(c))))
                        .then(Commands.literal("home")
                                .executes(c -> home(c.getSource(), name(c), BlockPos.containing(c.getSource().getPosition())))
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(c -> home(c.getSource(), name(c), BlockPosArgument.getBlockPos(c, "pos")))))
                        .then(Commands.literal("name")
                                .then(Commands.argument("newName", StringArgumentType.greedyString())
                                        .executes(c -> rename(c.getSource(), name(c), StringArgumentType.getString(c, "newName"))))));
    }

    /**
     * The names of the NPCs within lookup range, as the argument spells them: spaces written as {@code _}, or
     * quoted when that spelling would not find the NPC again (a name holding both {@code _} and a space).
     */
    static List<String> suggestions(CommandSourceStack source) {
        Vec3 pos = source.getPosition();
        AABB box = new AABB(BlockPos.containing(pos)).inflate(LOOKUP_RANGE);
        List<String> out = new ArrayList<>();
        for (EntityCustomNpc npc : source.getLevel().getEntitiesOfClass(EntityCustomNpc.class, box)) {
            String name = npc.display.getName();
            if (name.isEmpty()) {
                continue;
            }
            String word = name.replace(' ', '_');
            if (isBareWord(word) && nameMatches(name, word)) {
                out.add(word);
                continue;
            }
            String quoted = StringArgumentType.escapeIfRequired(name);
            if (parsesBackTo(quoted, name)) {
                out.add(quoted);
            }
        }
        return out.stream().distinct().toList();
    }

    private static boolean isBareWord(String word) {
        return !word.isEmpty() && !StringReader.isQuotedStringStart(word.charAt(0));
    }

    private static boolean parsesBackTo(String text, String name) {
        try {
            return NpcNameArgument.npcName().parse(new StringReader(text)).equals(name);
        } catch (CommandSyntaxException e) {
            return false;
        }
    }

    private static String name(CommandContext<CommandSourceStack> context) {
        return NpcNameArgument.getName(context, "name");
    }

    /**
     * The NPC's name equals {@code arg} ignoring case, where {@code _} and {@code %} in {@code arg} also
     * match a space (a literal {@code _} still matches itself, so {@code Guard_1} is found).
     */
    public static boolean nameMatches(String npcName, String arg) {
        return npcName.equalsIgnoreCase(arg) || npcName.equalsIgnoreCase(arg.replace('_', ' ').replace('%', ' '));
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

    /** Sets the home block and, so the NPC does not walk to another dimension's coordinates, its home dimension. */
    private static int home(CommandSourceStack source, String name, BlockPos pos) throws CommandSyntaxException {
        EntityCustomNpc npc = find(source, name);
        npc.ai.setStartPos(pos);
        npc.setHomeDimension(npc.level().dimension().identifier().toString());
        source.sendSuccess(() -> Component.literal("Home set to " + pos.getX() + " " + pos.getY() + " " + pos.getZ()
                + " for " + npc.display.getName()), false);
        return 1;
    }

    private static int rename(CommandSourceStack source, String name, String newName) throws CommandSyntaxException {
        EntityCustomNpc npc = find(source, name);
        npc.display.setName(newName);
        source.sendSuccess(() -> Component.literal("Renamed NPC to " + newName), false);
        return 1;
    }
}
