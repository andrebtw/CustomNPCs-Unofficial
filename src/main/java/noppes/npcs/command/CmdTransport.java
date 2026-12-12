package noppes.npcs.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.transport.PlayerTransportData;
import noppes.npcs.transport.TransportCategory;
import noppes.npcs.transport.TransportLocation;
import noppes.npcs.transport.TransportRegistry;
import noppes.npcs.transport.Transports;

/**
 * {@code /noppes transport list [<category>] | unlock|lock|travel <players> <location>} (new; the 1.12.2 transporter
 * had no command). {@code <location>} is an id, else a name; {@code <category>} a title.
 */
public final class CmdTransport {

    private static final DynamicCommandExceptionType UNKNOWN_LOCATION =
            new DynamicCommandExceptionType(arg -> Component.literal("Unknown transport location \"" + arg + "\""));
    private static final DynamicCommandExceptionType UNKNOWN_CATEGORY =
            new DynamicCommandExceptionType(arg -> Component.literal("Unknown transport category \"" + arg + "\""));

    private CmdTransport() {}

    /** What one verb does to one player; returns the reply. */
    private interface PlayerAction {
        String apply(ServerPlayer player, TransportLocation location);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("transport")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("list")
                        .executes(c -> list(c, null))
                        .then(Commands.argument("category", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        TransportRegistry.get(c.getSource().getServer()).categories().stream()
                                                .map(t -> StringArgumentType.escapeIfRequired(t.title())).toList(), b))
                                .executes(c -> list(c, StringArgumentType.getString(c, "category")))))
                .then(Commands.literal("unlock").then(players(CmdTransport::unlock)))
                .then(Commands.literal("lock").then(players(CmdTransport::lock)))
                .then(Commands.literal("travel").then(players(CmdTransport::travel)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> players(PlayerAction action) {
        return Commands.argument("players", EntityArgument.players())
                .then(Commands.argument("location", StringArgumentType.string())
                        .suggests((c, b) -> {
                            List<String> suggestions = new ArrayList<>();
                            for (TransportCategory category : TransportRegistry.get(c.getSource().getServer()).categories()) {
                                for (TransportLocation loc : category.locations().values()) {
                                    suggestions.add(String.valueOf(loc.id()));
                                    suggestions.add(StringArgumentType.escapeIfRequired(loc.name()));
                                }
                            }
                            return SharedSuggestionProvider.suggest(suggestions, b);
                        })
                        .executes(c -> {
                            TransportLocation location = location(c);
                            Collection<ServerPlayer> players = EntityArgument.getPlayers(c, "players");
                            for (ServerPlayer player : players) {
                                reply(c, action.apply(player, location));
                            }
                            return players.size();
                        }));
    }

    /** The location with this id, else this name (ignoring case). */
    private static TransportLocation location(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String arg = StringArgumentType.getString(context, "location");
        TransportRegistry registry = TransportRegistry.get(context.getSource().getServer());
        TransportLocation location = null;
        try {
            location = registry.location(Integer.parseInt(arg));
        } catch (NumberFormatException ignored) {
            // not an id: try the name
        }
        if (location == null) {
            location = registry.byName(arg);
        }
        if (location == null) {
            throw UNKNOWN_LOCATION.create(arg);
        }
        return location;
    }

    private static String name(ServerPlayer player) {
        return "Player \"" + player.getName().getString() + "\"";
    }

    private static String unlock(ServerPlayer player, TransportLocation location) {
        Transports.unlock(player, location.id());
        return name(player) + " unlocked location " + location.id();
    }

    private static String lock(ServerPlayer player, TransportLocation location) {
        PlayerTransportData data = Transports.data(player);
        data.remove(location.id());
        return name(player) + " locked location " + location.id();
    }

    private static String travel(ServerPlayer player, TransportLocation location) {
        Transports.TravelResult result = Transports.travel(player, location.id());
        return result == Transports.TravelResult.TRAVELLED
                ? name(player) + " travelled to " + location.id()
                : name(player) + " could not travel to " + location.id() + ": " + result;
    }

    private static int list(CommandContext<CommandSourceStack> context, String category) throws CommandSyntaxException {
        TransportRegistry registry = TransportRegistry.get(context.getSource().getServer());
        List<TransportCategory> categories = registry.categories().stream()
                .filter(c -> category == null || c.title().equalsIgnoreCase(category)).toList();
        if (category != null && categories.isEmpty()) {
            throw UNKNOWN_CATEGORY.create(category);
        }
        record Line(int id, String text) {}
        List<Line> lines = new ArrayList<>();
        for (TransportCategory c : categories) {
            for (TransportLocation loc : c.locations().values()) {
                lines.add(new Line(loc.id(), loc.id() + ": " + c.title() + "/" + loc.name() + " " + loc.type() + " "
                        + loc.dimension() + " " + loc.pos().getX() + " " + loc.pos().getY() + " " + loc.pos().getZ()));
            }
        }
        lines.sort(Comparator.comparingInt(Line::id));
        reply(context, "--- Transport ---");
        lines.forEach(line -> reply(context, line.text()));
        reply(context, "------------------------------------");
        return lines.size();
    }

    private static void reply(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
    }
}
