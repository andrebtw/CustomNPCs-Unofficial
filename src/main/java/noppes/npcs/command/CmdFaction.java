package noppes.npcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.faction.Faction;
import noppes.npcs.faction.FactionRegistry;
import noppes.npcs.faction.PlayerFactionPoints;
import noppes.npcs.registry.NpcAttachments;

/**
 * {@code /noppes faction <players> <faction> add|subtract|set <points> | reset | drop}
 * (1.12.2 {@code CmdFaction}, online players only; points never go below 0).
 */
public final class CmdFaction {

    private static final DynamicCommandExceptionType UNKNOWN =
            new DynamicCommandExceptionType(arg -> Component.literal("Unknown FactionID \"" + arg + "\""));

    private CmdFaction() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("faction")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("players", EntityArgument.players())
                        .then(Commands.argument("faction", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(suggestions(c.getSource()), b))
                                .then(Commands.literal("add").then(points(CmdFaction::add)))
                                .then(Commands.literal("subtract").then(points(CmdFaction::subtract)))
                                .then(Commands.literal("set").then(points(CmdFaction::set)))
                                .then(Commands.literal("reset").executes(c -> apply(c, CmdFaction::reset)))
                                .then(Commands.literal("drop").executes(c -> apply(c, CmdFaction::drop)))));
    }

    private interface Action {
        void run(CommandContext<CommandSourceStack> context, ServerPlayer player, Faction faction);
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Integer> points(Action action) {
        return Commands.argument("points", IntegerArgumentType.integer())
                .executes(c -> apply(c, action));
    }

    private static Collection<String> suggestions(CommandSourceStack source) {
        java.util.List<String> all = new java.util.ArrayList<>();
        for (Faction faction : FactionRegistry.get(source.getServer()).all()) {
            all.add(String.valueOf(faction.id));
            all.add(StringArgumentType.escapeIfRequired(faction.name));
        }
        return all;
    }

    private static int apply(CommandContext<CommandSourceStack> context, Action action) throws CommandSyntaxException {
        String arg = StringArgumentType.getString(context, "faction");
        Faction faction = FactionRegistry.get(context.getSource().getServer()).find(arg);
        if (faction == null) {
            throw UNKNOWN.create(arg);
        }
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        for (ServerPlayer player : players) {
            action.run(context, player, faction);
        }
        return players.size();
    }

    private static PlayerFactionPoints data(ServerPlayer player) {
        return player.getData(NpcAttachments.FACTION_POINTS);
    }

    private static void reply(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
    }

    private static String name(ServerPlayer player) {
        return player.getName().getString();
    }

    private static void add(CommandContext<CommandSourceStack> c, ServerPlayer player, Faction faction) {
        int n = IntegerArgumentType.getInteger(c, "points");
        data(player).add(faction, n);
        reply(c, n + " points added to player \"" + name(player) + "\" Faction ID: " + faction.id);
    }

    private static void subtract(CommandContext<CommandSourceStack> c, ServerPlayer player, Faction faction) {
        int n = IntegerArgumentType.getInteger(c, "points");
        data(player).add(faction, n == Integer.MIN_VALUE ? Integer.MIN_VALUE : -n);
        reply(c, n + " points subtracted from player \"" + name(player) + "\" Faction ID: " + faction.id);
    }

    private static void set(CommandContext<CommandSourceStack> c, ServerPlayer player, Faction faction) {
        data(player).set(faction.id, IntegerArgumentType.getInteger(c, "points"));
        reply(c, "Player \"" + name(player) + "\" Faction ID: " + faction.id + " set to " + data(player).get(faction));
    }

    private static void reset(CommandContext<CommandSourceStack> c, ServerPlayer player, Faction faction) {
        data(player).set(faction.id, faction.defaultPoints);
        reply(c, "Player \"" + name(player) + "\" Faction ID: " + faction.id + " reset to " + data(player).get(faction));
    }

    private static void drop(CommandContext<CommandSourceStack> c, ServerPlayer player, Faction faction) {
        data(player).remove(faction.id);
        reply(c, "Player \"" + name(player) + "\" has Faction ID: " + faction.id + " removed");
    }
}
