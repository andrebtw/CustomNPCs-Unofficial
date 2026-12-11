package noppes.npcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.dialog.Dialog;
import noppes.npcs.dialog.DialogRegistry;
import noppes.npcs.dialog.PlayerDialogData;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.registry.NpcAttachments;

/**
 * {@code /noppes dialog read|unread <players> <dialog> | reload | list [<category>]} (1.12.2 {@code CmdDialog}, online
 * players only; {@code list} is new, {@code show} is not ported).
 */
public final class CmdDialog {

    private static final DynamicCommandExceptionType UNKNOWN_DIALOG =
            new DynamicCommandExceptionType(id -> Component.literal("Unknown dialog id: " + id));
    private static final DynamicCommandExceptionType UNKNOWN_CATEGORY =
            new DynamicCommandExceptionType(name -> Component.literal("Unknown dialog category \"" + name + "\""));

    private CmdDialog() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("dialog")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("read").then(players(true)))
                .then(Commands.literal("unread").then(players(false)))
                .then(Commands.literal("reload").executes(CmdDialog::reload))
                .then(Commands.literal("list")
                        .executes(c -> list(c, null))
                        .then(Commands.argument("category", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        DialogRegistry.get(c.getSource().getServer()).categories().stream()
                                                .map(StringArgumentType::escapeIfRequired).toList(), b))
                                .executes(c -> list(c, StringArgumentType.getString(c, "category")))));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> players(boolean read) {
        return Commands.argument("players", EntityArgument.players())
                .then(Commands.argument("dialog", IntegerArgumentType.integer())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                DialogRegistry.get(c.getSource().getServer()).all().stream()
                                        .map(d -> String.valueOf(d.id)).toList(), b))
                        .executes(c -> mark(c, read)));
    }

    private static int mark(CommandContext<CommandSourceStack> context, boolean read) throws CommandSyntaxException {
        int id = IntegerArgumentType.getInteger(context, "dialog");
        Dialog dialog = DialogRegistry.get(context.getSource().getServer()).get(id);
        if (dialog == null) {
            throw UNKNOWN_DIALOG.create(id);
        }
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        for (ServerPlayer player : players) {
            PlayerDialogData data = player.getData(NpcAttachments.DIALOG_DATA);
            if (read) {
                data.read(dialog.id);
                // a completion check can finish a quest and so change the active map
                for (int questId : new ArrayList<>(player.getData(NpcAttachments.QUEST_DATA).active().keySet())) {
                    PlayerQuests.checkCompletion(player, questId);
                }
            } else {
                data.remove(dialog.id);
            }
            reply(context, "Player \"" + player.getName().getString() + "\" " + (read ? "read" : "unread")
                    + " dialog " + dialog.id);
        }
        return players.size();
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        var server = context.getSource().getServer();
        DialogRegistry registry = DialogRegistry.get(server);
        registry.load(server.registryAccess());
        reply(context, "Loaded " + registry.all().size() + " dialogs in " + registry.categories().size() + " categories");
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context, String category) throws CommandSyntaxException {
        DialogRegistry registry = DialogRegistry.get(context.getSource().getServer());
        if (category != null && !registry.categories().contains(category)) {
            throw UNKNOWN_CATEGORY.create(category);
        }
        List<String> lines = new ArrayList<>();
        for (Dialog dialog : registry.all()) {
            if (category == null || dialog.category.equals(category)) {
                lines.add(dialog.id + ": " + dialog.category + "/" + dialog.title());
            }
        }
        reply(context, "--- Dialogs ---");
        lines.forEach(line -> reply(context, line));
        reply(context, "------------------------------------");
        return lines.size();
    }

    private static void reply(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
    }
}
