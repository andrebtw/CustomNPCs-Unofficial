package noppes.npcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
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
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.storage.TagValueInput;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueOutput;
import noppes.npcs.CustomNpcs;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcEntities;

/** {@code /noppes clone add|del|list|spawn|grid} (1.12.2 {@code CmdClone}). */
public final class CmdClone {

    private static final int FIRST_TAB = 1;
    private static final int LAST_TAB = 9;

    private static final DynamicCommandExceptionType INVALID_NAME =
            new DynamicCommandExceptionType(name -> Component.literal("Invalid clone name \"" + name + "\""));
    private static final DynamicCommandExceptionType SAVE_FAILED =
            new DynamicCommandExceptionType(name -> Component.literal("Could not save clone \"" + name + "\""));
    private static final DynamicCommandExceptionType UNREADABLE =
            new DynamicCommandExceptionType(name -> Component.literal("Clone \"" + name + "\" could not be read"));
    private static final Dynamic2CommandExceptionType NOT_NPC = new Dynamic2CommandExceptionType((name, id) ->
            Component.literal("Clone \"" + name + "\" is not a CustomNPCs NPC (" + id + ")"));
    private static final int MAX_GRID = 32;
    private static final SimpleCommandExceptionType DEAD_NPC =
            new SimpleCommandExceptionType(Component.literal("Cannot save a dead NPC"));

    /** The tab numbers 1 to 9. */
    public static final SuggestionProvider<CommandSourceStack> TABS = (c, b) ->
            SharedSuggestionProvider.suggest(java.util.stream.IntStream.rangeClosed(FIRST_TAB, LAST_TAB)
                    .mapToObj(Integer::toString).toList(), b);

    private CmdClone() {}

    /**
     * Clone names in the tab given by the argument {@code tabArgName} if the context has it, else in every tab. The
     * clone name comes before the tab in every clone command, so while it is typed the tab is not parsed yet and
     * every tab is offered; each tab folder is listed once.
     */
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
                List<String> names = store.list(tab);
                for (String name : names) {
                    out.add(spelled(names, name));
                }
            }
            return SharedSuggestionProvider.suggest(out.stream().distinct().toList(), b);
        };
    }

    /** The word for a name as 2d-1 NPC names are completed: spaces as underscores, quoted if that would not find it. */
    private static String spelled(List<String> tabNames, String name) {
        String word = name.replace(' ', '_');
        if (word.indexOf('"') < 0 && word.indexOf('\'') < 0
                && CloneStore.resolve(tabNames, word).filter(name::equals).isPresent()) {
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
                .then(Commands.literal("spawn")
                        .then(Commands.argument("cloneName", NpcNameArgument.npcName())
                                .suggests(cloneNames("tab"))
                                .then(Commands.argument("tab", IntegerArgumentType.integer(FIRST_TAB, LAST_TAB))
                                        .suggests(TABS)
                                        .executes(c -> spawn(c, BlockPos.containing(c.getSource().getPosition()), null))
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                .executes(c -> spawn(c, BlockPosArgument.getBlockPos(c, "pos"), null))
                                                .then(Commands.argument("newName", StringArgumentType.greedyString())
                                                        .executes(c -> spawn(c, BlockPosArgument.getBlockPos(c, "pos"),
                                                                StringArgumentType.getString(c, "newName"))))))))
                .then(Commands.literal("grid")
                        .then(Commands.argument("cloneName", NpcNameArgument.npcName())
                                .suggests(cloneNames("tab"))
                                .then(Commands.argument("tab", IntegerArgumentType.integer(FIRST_TAB, LAST_TAB))
                                        .suggests(TABS)
                                        .then(Commands.argument("length", IntegerArgumentType.integer(1, MAX_GRID))
                                                .then(Commands.argument("width", IntegerArgumentType.integer(1, MAX_GRID))
                                                        .executes(c -> grid(c, BlockPos.containing(c.getSource().getPosition()), null))
                                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                                .executes(c -> grid(c, BlockPosArgument.getBlockPos(c, "pos"), null))
                                                                .then(Commands.argument("newName", StringArgumentType.greedyString())
                                                                        .executes(c -> grid(c, BlockPosArgument.getBlockPos(c, "pos"),
                                                                                StringArgumentType.getString(c, "newName"))))))))))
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

    /**
     * The entity data of the clone the command names, upgraded once; the cause of a failure is logged.
     * Data of an entity other than a CustomNPCs NPC is refused; that of a 1.12.2 model NPC is used with one warning.
     */
    private static CompoundTag readEntityData(CommandContext<CommandSourceStack> c, String[] shownName)
            throws CommandSyntaxException {
        CommandSourceStack source = c.getSource();
        int tab = IntegerArgumentType.getInteger(c, "tab");
        String arg = NpcNameArgument.getName(c, "cloneName");
        CloneStore store = CloneStore.of(source.getServer());
        String name = store.resolve(tab, arg).orElse(null);
        if (name == null) {
            throw new SimpleCommandExceptionType(Component.literal("Clone \"" + arg + "\" not found in tab " + tab)).create();
        }
        shownName[0] = name;
        CloneStore.CloneFile file;
        try {
            file = store.read(tab, name);
        } catch (CloneStore.ReadException e) {
            CustomNpcs.LOGGER.warn("Clone \"{}\" in tab {} could not be read", name, tab, e);
            throw UNREADABLE.create(name);
        }
        // Checked before the upgrade, so a refused clone logs one line and nothing about its keys.
        String id = CloneStore.entityId(file.data()).orElse("");
        switch (CloneStore.entityKind(file.data())) {
            case NPC -> { }
            case LEGACY_MODEL -> CustomNpcs.LOGGER.warn(
                    "Clone \"{}\" in tab {} is a 1.12.2 {} NPC; it spawns as the custom NPC without that model", name, tab, id);
            case NOT_NPC -> {
                CustomNpcs.LOGGER.warn("Clone \"{}\" in tab {} is not a CustomNPCs NPC ({}); not spawned", name, tab, id);
                throw NOT_NPC.create(name, id);
            }
        }
        try {
            return file.entityData(source.registryAccess());
        } catch (RuntimeException e) {
            CustomNpcs.LOGGER.warn("Clone \"{}\" in tab {} could not be read", name, tab, e);
            throw UNREADABLE.create(name);
        }
    }

    private static int spawn(CommandContext<CommandSourceStack> c, BlockPos pos, @Nullable String newName)
            throws CommandSyntaxException {
        CommandSourceStack source = c.getSource();
        String[] name = new String[1];
        CompoundTag data = readEntityData(c, name);
        EntityCustomNpc npc = spawnClone(source.getLevel(), data, pos, newName);
        if (npc == null) {
            CustomNpcs.LOGGER.warn("Clone \"{}\" could not be turned into an NPC", name[0]);
            throw UNREADABLE.create(name[0]);
        }
        source.sendSuccess(() -> Component.literal("Spawned \"" + npc.display.getName() + "\""), false);
        return 1;
    }

    private static int grid(CommandContext<CommandSourceStack> c, BlockPos pos, @Nullable String newName)
            throws CommandSyntaxException {
        CommandSourceStack source = c.getSource();
        ServerLevel level = source.getLevel();
        int length = IntegerArgumentType.getInteger(c, "length");
        int width = IntegerArgumentType.getInteger(c, "width");
        String[] name = new String[1];
        CompoundTag data = readEntityData(c, name);
        int spawned = 0;
        for (int x = 0; x < length; x++) {
            for (int z = 0; z < width; z++) {
                BlockPos target = pos.offset(x, 0, z);
                EntityCustomNpc npc = spawnClone(level, data.copy(), findGround(level, target), newName);
                if (npc == null) {
                    CustomNpcs.LOGGER.warn("Clone \"{}\" could not be turned into an NPC", name[0]);
                    if (spawned == 0) {
                        throw UNREADABLE.create(name[0]);
                    }
                    continue;
                }
                spawned++;
            }
        }
        int count = spawned;
        String shown = newName != null && !newName.isEmpty() ? newName.replace('%', ' ') : name[0];
        source.sendSuccess(() -> Component.literal("Spawned " + count + " copies of \"" + shown + "\""), false);
        return count;
    }

    /**
     * The block an NPC at {@code target} stands in: the first block from 2 below to 8 above {@code target} that
     * has a solid block under it and a clear block over it (1.12.2: the first that "causes suffocation" under one
     * that does not), else {@code target}.
     */
    private static BlockPos findGround(ServerLevel level, BlockPos target) {
        BlockPos base = target.below(2);
        for (int y = 0; y < 10; y++) {
            BlockPos ground = base.above(y);
            if (level.getBlockState(ground).isSuffocating(level, ground)
                    && !level.getBlockState(ground.above()).isSuffocating(level, ground.above())) {
                return ground.above();
            }
        }
        return target;
    }

    /**
     * Spawns a copy of {@code entityData} (cleaned with {@link CloneStore#cleanTags}; a new UUID) standing in
     * {@code pos}, centred, yaw 0, with {@code pos} as its start position and the level as its home dimension.
     * {@code newName} ({@code %} for a space) renames it. Null if the data does not make an NPC.
     */
    @Nullable
    public static EntityCustomNpc spawnClone(ServerLevel level, CompoundTag entityData, BlockPos pos,
            @Nullable String newName) {
        CloneStore.cleanTags(entityData);
        var created = EntityType.create(NpcEntities.CUSTOM_NPC.get(),
                TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), entityData), level,
                EntitySpawnReason.COMMAND);
        if (created.isEmpty() || !(created.get() instanceof EntityCustomNpc npc)) {
            return null;
        }
        npc.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        npc.setYHeadRot(0f);
        npc.setYBodyRot(0f);
        npc.ai.setStartPos(pos);
        npc.setHomeDimension(level.dimension().identifier().toString());
        if (newName != null && !newName.isEmpty()) {
            npc.display.setName(newName.replace('%', ' '));
        }
        level.addFreshEntity(npc);
        return npc;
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
