package noppes.npcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.quest.Quest;
import noppes.npcs.quest.QuestObjective;
import noppes.npcs.quest.QuestRegistry;
import noppes.npcs.registry.NpcAttachments;

/**
 * {@code /noppes quest start|finish|stop|remove <players> <quest> | objective <player> <quest> [<objective> [<value>]]
 * | reload | list [<category>]} (1.12.2 {@code CmdQuest}, online players only; {@code list} is new). {@code <quest>} is
 * an id, else a title.
 */
public final class CmdQuest {

    private static final DynamicCommandExceptionType UNKNOWN_QUEST =
            new DynamicCommandExceptionType(arg -> Component.literal("Unknown Quest ID \"" + arg + "\""));
    private static final DynamicCommandExceptionType NOT_SET_UP =
            new DynamicCommandExceptionType(id -> Component.literal("Quest " + id + " is not set up"));
    private static final DynamicCommandExceptionType NOT_ACTIVE =
            new DynamicCommandExceptionType(id -> Component.literal("Player doesnt have quest active ID:" + id));
    private static final DynamicCommandExceptionType BAD_OBJECTIVE =
            new DynamicCommandExceptionType(max -> Component.literal("Invalid objective number was given ( 0<>" + max + ")"));
    private static final DynamicCommandExceptionType BAD_VALUE =
            new DynamicCommandExceptionType(value -> Component.literal("Value must be an integer. (" + value + ")"));
    private static final DynamicCommandExceptionType PROGRESS_REFUSED =
            new DynamicCommandExceptionType(message -> Component.literal(String.valueOf(message)));
    private static final SimpleCommandExceptionType ITEM_TASK =
            new SimpleCommandExceptionType(Component.literal("Cant set the progress of ItemTask"));
    private static final DynamicCommandExceptionType UNKNOWN_CATEGORY =
            new DynamicCommandExceptionType(name -> Component.literal("Unknown quest category \"" + name + "\""));

    private CmdQuest() {}

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("quest")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("start").then(players(CmdQuest::start)))
                .then(Commands.literal("finish").then(players(CmdQuest::finish)))
                .then(Commands.literal("stop").then(players(CmdQuest::stop)))
                .then(Commands.literal("remove").then(players(CmdQuest::remove)))
                .then(Commands.literal("objective")
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(questArgument()
                                        .executes(c -> objective(c, null, null))
                                        .then(Commands.argument("objective", IntegerArgumentType.integer())
                                                .executes(c -> objective(c, IntegerArgumentType.getInteger(c, "objective"), null))
                                                .then(Commands.argument("value", StringArgumentType.word())
                                                        .executes(c -> objective(c,
                                                                IntegerArgumentType.getInteger(c, "objective"),
                                                                StringArgumentType.getString(c, "value"))))))))
                .then(Commands.literal("reload").executes(CmdQuest::reload))
                .then(Commands.literal("list")
                        .executes(c -> list(c, null))
                        .then(Commands.argument("category", StringArgumentType.string())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        QuestRegistry.get(c.getSource().getServer()).categories().stream()
                                                .map(StringArgumentType::escapeIfRequired).toList(), b))
                                .executes(c -> list(c, StringArgumentType.getString(c, "category")))));
    }

    /** What one verb does to one player; returns the reply. */
    private interface PlayerAction {
        String apply(ServerPlayer player, Quest quest) throws CommandSyntaxException;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> players(PlayerAction action) {
        return Commands.argument("players", EntityArgument.players())
                .then(questArgument().executes(c -> {
                    Quest quest = quest(c);
                    Collection<ServerPlayer> players = EntityArgument.getPlayers(c, "players");
                    for (ServerPlayer player : players) {
                        reply(c, action.apply(player, quest));
                    }
                    return players.size();
                }));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, ?> questArgument() {
        return Commands.argument("quest", StringArgumentType.string())
                .suggests((c, b) -> {
                    List<String> suggestions = new ArrayList<>();
                    for (Quest quest : QuestRegistry.get(c.getSource().getServer()).all()) {
                        suggestions.add(String.valueOf(quest.id));
                        suggestions.add(StringArgumentType.escapeIfRequired(quest.title()));
                    }
                    return SharedSuggestionProvider.suggest(suggestions, b);
                });
    }

    /** The quest with this id, else this title (1.12.2 {@code getQuest}). */
    private static Quest quest(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String arg = StringArgumentType.getString(context, "quest");
        QuestRegistry registry = QuestRegistry.get(context.getSource().getServer());
        Quest quest = null;
        try {
            quest = registry.get(Integer.parseInt(arg));
        } catch (NumberFormatException ignored) {
            // not an id: try the title
        }
        if (quest == null) {
            quest = registry.byTitle(arg);
        }
        if (quest == null) {
            throw UNKNOWN_QUEST.create(arg);
        }
        return quest;
    }

    private static String name(ServerPlayer player) {
        return "Player \"" + player.getName().getString() + "\"";
    }

    private static String start(ServerPlayer player, Quest quest) throws CommandSyntaxException {
        // forced, as 1.12.2 (skipBeAccepted): repeat rules and level do not apply
        if (PlayerQuests.start(player, quest, true) != PlayerQuests.StartResult.STARTED) {
            throw NOT_SET_UP.create(quest.id);
        }
        return name(player) + " started the quest ID: " + quest.id;
    }

    private static String finish(ServerPlayer player, Quest quest) {
        PlayerQuests.finish(player, quest, false);
        return name(player) + " finished the quest ID: " + quest.id;
    }

    private static String stop(ServerPlayer player, Quest quest) {
        return PlayerQuests.stop(player, quest.id)
                ? name(player) + " stopped the quest ID: " + quest.id
                : name(player) + " does not have quest ID: " + quest.id + " active";
    }

    private static String remove(ServerPlayer player, Quest quest) {
        PlayerQuests.remove(player, quest.id);
        return name(player) + " has quest ID: " + quest.id + " removed";
    }

    private static int objective(CommandContext<CommandSourceStack> context, Integer index, String value)
            throws CommandSyntaxException {
        Quest quest = quest(context);
        ServerPlayer player = EntityArgument.getPlayer(context, "player");
        if (!player.getData(NpcAttachments.QUEST_DATA).active().containsKey(quest.id)) {
            throw NOT_ACTIVE.create(quest.id);
        }
        List<QuestObjective> objectives = quest.objectives();
        if (index == null) {
            for (int i = 0; i < objectives.size(); i++) {
                reply(context, line(quest, i, PlayerQuests.progress(player, quest, objectives.get(i))));
            }
            return objectives.size();
        }
        if (index < 0 || index >= objectives.size()) {
            throw BAD_OBJECTIVE.create(objectives.size() - 1);
        }
        QuestObjective objective = objectives.get(index);
        int current = PlayerQuests.progress(player, quest, objective);
        if (value == null) {
            reply(context, line(quest, index, current));
            return 1;
        }
        int number;
        try {
            number = Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw BAD_VALUE.create(value);
        }
        if (objective.type == EnumQuestTask.ITEM) {
            throw ITEM_TASK.create();
        }
        if (value.startsWith("+") || value.startsWith("-")) {
            number = Math.max(0, Math.min(objective.maxProgress, current + number));
        }
        try {
            PlayerQuests.setProgress(player, quest, objective, number);
        } catch (IllegalArgumentException e) {
            throw PROGRESS_REFUSED.create(e.getMessage());
        }
        // the quest may have finished (and so no longer have progress): report the value that was set
        reply(context, line(quest, index, number));
        return 1;
    }

    private static String line(Quest quest, int index, int progress) {
        QuestObjective o = quest.objectives().get(index);
        String target = switch (o.type) {
            case ITEM, CRAFT -> o.itemTag.getStringOr("id", "");
            case DIALOG -> String.valueOf(o.targetId);
            default -> o.targetName;
        };
        return index + ": " + o.type + " " + target + " " + progress + "/" + o.maxProgress;
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        var server = context.getSource().getServer();
        QuestRegistry registry = QuestRegistry.get(server);
        registry.load(server.registryAccess());
        reply(context, "Loaded " + registry.all().size() + " quests in " + registry.categories().size() + " categories");
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context, String category) throws CommandSyntaxException {
        QuestRegistry registry = QuestRegistry.get(context.getSource().getServer());
        if (category != null && !registry.categories().contains(category)) {
            throw UNKNOWN_CATEGORY.create(category);
        }
        List<String> lines = new ArrayList<>();
        for (Quest quest : registry.all()) {
            if (category == null || quest.category.equals(category)) {
                lines.add(quest.id + ": " + quest.category + "/" + quest.title());
            }
        }
        reply(context, "--- Quests ---");
        lines.forEach(line -> reply(context, line));
        reply(context, "------------------------------------");
        return lines.size();
    }

    private static void reply(CommandContext<CommandSourceStack> context, String text) {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
    }
}
