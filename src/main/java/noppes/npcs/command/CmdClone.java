package noppes.npcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueOutput;
import noppes.npcs.CustomNpcs;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.entity.EntityCustomNpc;

/** {@code /noppes clone add|del|list} (1.12.2 {@code CmdClone}); {@code spawn} and {@code grid} follow. */
public final class CmdClone {

    private static final int FIRST_TAB = 1;
    private static final int LAST_TAB = 9;

    private static final DynamicCommandExceptionType INVALID_NAME =
            new DynamicCommandExceptionType(name -> Component.literal("Invalid clone name \"" + name + "\""));
    private static final DynamicCommandExceptionType SAVE_FAILED =
            new DynamicCommandExceptionType(name -> Component.literal("Could not save clone \"" + name + "\""));
    private static final SimpleCommandExceptionType DEAD_NPC =
            new SimpleCommandExceptionType(Component.literal("Cannot save a dead NPC"));

    /** The tab numbers 1 to 9. */
    public static final SuggestionProvider<CommandSourceStack> TABS = (c, b) ->
            SharedSuggestionProvider.suggest(java.util.stream.IntStream.rangeClosed(FIRST_TAB, LAST_TAB)
                    .mapToObj(Integer::toString).toList(), b);

    private CmdClone() {}

    /** Clone names in the tab given by the argument {@code tabArgName}, or in every tab if it is not parsed yet. */
    public static SuggestionProvider<CommandSourceStack> cloneNames(String tabArgName) {
        return (c, b) -> {
            CloneStore store = CloneStore.of(c.getSource().getServer());
            List<Integer> tabs = new ArrayList<>();
            try {
                tabs.add(IntegerArgumentType.getInteger(c, tabArgName));
            } catch (IllegalArgumentException e) {
                for (int tab = FIRST_TAB; tab <= LAST_TAB; tab++) {
                    tabs.add(tab);
                }
            }
            List<String> out = new ArrayList<>();
            for (int tab : tabs) {
                for (String name : store.list(tab)) {
                    out.add(spelled(store, tab, name));
                }
            }
            return SharedSuggestionProvider.suggest(out.stream().distinct().toList(), b);
        };
    }

    /** The word for a name as 2d-1 NPC names are completed: spaces as underscores, quoted if that would not find it. */
    private static String spelled(CloneStore store, int tab, String name) {
        String word = name.replace(' ', '_');
        if (word.indexOf('"') < 0 && word.indexOf('\'') < 0 && store.resolve(tab, word).filter(name::equals).isPresent()) {
            return word;
        }
        return StringArgumentType.escapeIfRequired(name);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("clone")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("add")
                        .then(Commands.argument("npc", NpcNameArgument.npcName())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(CmdNpc.suggestions(c.getSource()), b))
                                .then(Commands.argument("tab", IntegerArgumentType.integer(FIRST_TAB, LAST_TAB))
                                        .suggests(TABS)
                                        .executes(c -> add(c, null))
                                        .then(Commands.argument("cloneName", StringArgumentType.greedyString())
                                                .executes(c -> add(c, StringArgumentType.getString(c, "cloneName")))))))
                .then(Commands.literal("del")
                        .then(Commands.argument("cloneName", NpcNameArgument.npcName())
                                .suggests(cloneNames("tab"))
                                .then(Commands.argument("tab", IntegerArgumentType.integer(FIRST_TAB, LAST_TAB))
                                        .suggests(TABS)
                                        .executes(CmdClone::del))))
                .then(Commands.literal("list")
                        .then(Commands.argument("tab", IntegerArgumentType.integer(FIRST_TAB, LAST_TAB))
                                .suggests(TABS)
                                .executes(CmdClone::list)));
    }

    private static int add(CommandContext<CommandSourceStack> c, String cloneName) throws CommandSyntaxException {
        CommandSourceStack source = c.getSource();
        int tab = IntegerArgumentType.getInteger(c, "tab");
        EntityCustomNpc npc = CmdNpc.find(source, NpcNameArgument.getName(c, "npc"));
        if (npc.isKilled()) {
            throw DEAD_NPC.create();
        }
        String name = cloneName != null ? cloneName : npc.display.getName();
        String saved;
        try {
            saved = CloneStore.validName(name);
        } catch (CloneStore.InvalidNameException e) {
            throw INVALID_NAME.create(name);
        }
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, source.registryAccess());
        npc.saveWithoutId(out);
        CompoundTag data = out.buildResult();
        data.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(npc.getType()).toString());
        CloneStore.cleanTags(data);
        try {
            CloneStore.of(source.getServer()).write(tab, name, data);
        } catch (CloneStore.InvalidNameException e) {
            throw INVALID_NAME.create(name);
        } catch (IOException e) {
            CustomNpcs.LOGGER.error("Could not save clone \"{}\" to tab {}", name, tab, e);
            throw SAVE_FAILED.create(name);
        }
        source.sendSuccess(() -> Component.literal("Saved \"" + saved + "\" to tab " + tab), false);
        return 1;
    }

    private static int del(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack source = c.getSource();
        int tab = IntegerArgumentType.getInteger(c, "tab");
        String arg = NpcNameArgument.getName(c, "cloneName");
        CloneStore store = CloneStore.of(source.getServer());
        Optional<String> name = store.resolve(tab, arg);
        if (name.isEmpty() || !store.delete(tab, name.get())) {
            throw new SimpleCommandExceptionType(
                    Component.literal("Clone \"" + arg + "\" not found in tab " + tab)).create();
        }
        source.sendSuccess(() -> Component.literal("Deleted \"" + name.get() + "\" from tab " + tab), false);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        CommandSourceStack source = c.getSource();
        int tab = IntegerArgumentType.getInteger(c, "tab");
        List<String> names = CloneStore.of(source.getServer()).list(tab);
        send(source, "--- Stored NPCs --- (server side)");
        names.forEach(name -> send(source, name));
        send(source, "------------------------------------");
        return names.size();
    }

    private static void send(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }
}
