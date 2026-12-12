package noppes.npcs.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** The {@code /noppes} root command and its help (1.12.2 {@code CommandNoppes}/{@code CmdHelp}). */
public final class CommandNoppes {

    /**
     * One command in the help: its name, one-line description and sub-commands as {@code {name, description}}.
     * Every command listed here requires gamemaster; {@code help} itself needs no permission.
     */
    public record HelpEntry(String name, String description, List<String[]> subcommands) {}

    /** The ported commands, in help order. Add a command's entry here when it is registered. */
    public static final List<HelpEntry> HELP = new ArrayList<>(List.of(
            new HelpEntry("npc", "NPC operation", List.of(
                    new String[] {"create", "Creates an NPC"},
                    new String[] {"delete", "Delete an NPC"},
                    new String[] {"reset", "Resets the npc"},
                    new String[] {"home", "Set Home (respawn place)"},
                    new String[] {"name", "Set NPC name"})),
            new HelpEntry("faction", "Faction operations", List.of(
                    new String[] {"add", "Add points"},
                    new String[] {"subtract", "Subtract points"},
                    new String[] {"set", "Set points"},
                    new String[] {"reset", "Reset points to default"},
                    new String[] {"drop", "Drop relationship"})),
            new HelpEntry("clone", "Clone operation (server side)", List.of(
                    new String[] {"add", "Add NPC to clone storage"},
                    new String[] {"del", "Remove NPC from clone storage"},
                    new String[] {"list", "List NPCs from clone storage"},
                    new String[] {"spawn", "Spawn cloned NPC"},
                    new String[] {"grid", "Spawn multiple cloned NPCs in a grid"})),
            new HelpEntry("dialog", "Dialog operations", List.of(
                    new String[] {"read", "force read"},
                    new String[] {"unread", "force unread dialog"},
                    new String[] {"reload", "reload dialogs from disk"},
                    new String[] {"list", "list dialogs"})),
            new HelpEntry("quest", "Quest operations", List.of(
                    new String[] {"start", "Start a quest"},
                    new String[] {"finish", "Finish a quest"},
                    new String[] {"stop", "Stop a started quest"},
                    new String[] {"remove", "Removes a quest from finished and active quests"},
                    new String[] {"objective", "get/set objectives for quests progress"},
                    new String[] {"reload", "reload quests from disk"},
                    new String[] {"list", "list quests"})),
            new HelpEntry("transport", "Transport operations", List.of(
                    new String[] {"list", "list transport locations"},
                    new String[] {"unlock", "Unlock a location for players"},
                    new String[] {"lock", "Lock a location for players"},
                    new String[] {"travel", "Send players to a location"})),
            new HelpEntry("bank", "Bank operations", List.<String[]>of(
                    new String[] {"list", "list banks"})),
            new HelpEntry("mail", "Mail operations", List.of(
                    new String[] {"list", "list a player's mail"},
                    new String[] {"send", "Send a letter to players"})),
            new HelpEntry("slay", "Kills given entity within range. Also has all, mobs, animal options. Can have multiple types",
                    List.of()),
            new HelpEntry("config", "Some config things you can set", List.<String[]>of(
                    new String[] {"freezenpcs", "Freezes/Unfreezes npcs"}))));

    private static final DynamicCommandExceptionType UNKNOWN =
            new DynamicCommandExceptionType(name -> Component.literal("Unknown command " + name));
    private static final DynamicCommandExceptionType NOT_ALLOWED =
            new DynamicCommandExceptionType(name -> Component.literal("You are not allowed to use \"" + name + "\" command"));

    private CommandNoppes() {}

    public static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("noppes")
                .executes(CommandNoppes::help)
                .then(Commands.literal("help")
                        .executes(CommandNoppes::help)
                        .then(Commands.argument("command", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        allowed(c.getSource()) ? HELP.stream().map(HelpEntry::name).toList() : List.of(), b))
                                .executes(CommandNoppes::helpFor)))
                .then(CmdNpc.build())
                .then(CmdFaction.build())
                .then(CmdClone.build())
                .then(CmdDialog.build())
                .then(CmdQuest.build())
                .then(CmdTransport.build())
                .then(CmdBank.build())
                .then(CmdMail.build())
                .then(CmdSlay.build())
                .then(CmdConfig.build()));
    }

    private static boolean allowed(CommandSourceStack source) {
        return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static int help(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        send(source, "------Noppes Commands------");
        if (allowed(source)) {
            for (HelpEntry entry : HELP) {
                send(source, entry.name() + ": " + entry.description());
            }
        }
        return 1;
    }

    private static int helpFor(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        String name = StringArgumentType.getString(context, "command");
        HelpEntry entry = HELP.stream().filter(e -> e.name().equalsIgnoreCase(name)).findFirst()
                .orElseThrow(() -> UNKNOWN.create(name));
        if (!allowed(source)) {
            throw NOT_ALLOWED.create(entry.name());
        }
        send(source, "------" + entry.name() + " SubCommands------");
        for (String[] sub : entry.subcommands()) {
            send(source, sub[0] + ": " + sub[1]);
        }
        return 1;
    }

    private static void send(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }
}
