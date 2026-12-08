package noppes.npcs.gametest;

import static noppes.npcs.gametest.NpcCombatGameTests.CENTER;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcEntities;
import org.jspecify.annotations.Nullable;

/**
 * GameTests for the {@code /noppes} command (stage 2d-1), run in the combat arena. Tests share one
 * level and run in parallel, so every NPC a command looks up has a name unique to its test.
 */
public final class NpcCommandGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        FUNCTIONS.register("npc_create_spawns_named_npc_centred", () -> NpcCommandGameTests::npcCreateSpawnsNamedNpcCentred);
        FUNCTIONS.register("npc_lookup_picks_nearest", () -> NpcCommandGameTests::npcLookupPicksNearest);
        FUNCTIONS.register("npc_unknown_name_fails", () -> NpcCommandGameTests::npcUnknownNameFails);
        FUNCTIONS.register("npc_reset_restores_health", () -> NpcCommandGameTests::npcResetRestoresHealth);
        FUNCTIONS.register("npc_command_needs_gamemaster", () -> NpcCommandGameTests::npcCommandNeedsGamemaster);
        FUNCTIONS.register("command_tree_can_be_synced_to_clients", () -> NpcCommandGameTests::commandTreeCanBeSyncedToClients);
        FUNCTIONS.register("help_lists_npc_subcommands", () -> NpcCommandGameTests::helpListsNpcSubcommands);
        FUNCTIONS.register("npc_home_sets_start_pos", () -> NpcCommandGameTests::npcHomeSetsStartPos);
        FUNCTIONS.register("npc_home_moves_npc_home", () -> NpcCommandGameTests::npcHomeMovesNpcHome);
        FUNCTIONS.register("npc_home_replaces_foreign_home_dimension", () -> NpcCommandGameTests::npcHomeReplacesForeignHomeDimension);
        FUNCTIONS.register("npc_name_sets_display_name", () -> NpcCommandGameTests::npcNameSetsDisplayName);
    }

    private NpcCommandGameTests() {}

    /** The outcome of a command: its result, the messages it sent, and the error if it failed to run. */
    record CommandRun(int result, List<String> messages, @Nullable String error) {}

    /** Runs {@code command} as a gamemaster server source at {@code rel} (relative to the test) in the test's level. */
    static CommandRun run(GameTestHelper h, Vec3 rel, String command) {
        return run(h, rel, command, LevelBasedPermissionSet.GAMEMASTER);
    }

    static CommandRun run(GameTestHelper h, Vec3 rel, String command, PermissionSet permissions) {
        List<String> messages = new ArrayList<>();
        CommandSource recorder = new CommandSource() {
            @Override
            public void sendSystemMessage(Component component) { messages.add(component.getString()); }

            @Override
            public boolean acceptsSuccess() { return true; }

            @Override
            public boolean acceptsFailure() { return true; }

            @Override
            public boolean shouldInformAdmins() { return false; }
        };
        var level = h.getLevel();
        var source = new CommandSourceStack(recorder, h.absoluteVec(rel), Vec2.ZERO, level, permissions,
                "test", Component.literal("test"), level.getServer(), null);
        try {
            int result = level.getServer().getCommands().getDispatcher().execute(command, source);
            return new CommandRun(result, messages, null);
        } catch (CommandSyntaxException e) {
            return new CommandRun(-1, messages, e.getRawMessage().getString());
        }
    }

    /** The source position used by these tests: the centre of the arena's middle block. */
    private static Vec3 source() {
        return new Vec3(CENTER.getX() + 0.5, CENTER.getY(), CENTER.getZ() + 0.5);
    }

    private static List<EntityCustomNpc> named(GameTestHelper h, String name) {
        return h.getLevel().getEntitiesOfClass(EntityCustomNpc.class, AABB.ofSize(h.absoluteVec(source()), 80, 80, 80),
                npc -> npc.display.getName().equals(name));
    }

    private static EntityCustomNpc spawnNamed(GameTestHelper h, String name, double dx) {
        var npc = NpcCombatGameTests.npc(h, dx, 0);
        npc.display.setName(name);
        return npc;
    }

    private static void npcCreateSpawnsNamedNpcCentred(GameTestHelper h) {
        var run = run(h, source(), "noppes npc CmdCreate%A create");
        h.assertValueEqual(1, run.result(), "result");
        var found = named(h, "CmdCreate A");
        h.assertValueEqual(1, found.size(), "one NPC named 'CmdCreate A'");
        var npc = found.get(0);
        Vec3 centre = h.absoluteVec(source());
        h.assertTrue(Math.abs(npc.getX() - centre.x) < 0.01, "centred on x: " + npc.getX() + " vs " + centre.x);
        h.assertTrue(Math.abs(npc.getZ() - centre.z) < 0.01, "centred on z: " + npc.getZ() + " vs " + centre.z);
        h.assertValueEqual(0f, npc.getYRot(), "yaw");
        h.assertValueEqual(h.absolutePos(CENTER), npc.ai.getStartPos(), "start pos is the source block");
        npc.discard();
        h.succeed();
    }

    private static void npcLookupPicksNearest(GameTestHelper h) {
        var near = spawnNamed(h, "CmdNear", 2);
        var far = spawnNamed(h, "CmdNear", 9);
        var first = run(h, source(), "noppes npc CmdNear delete");
        h.assertValueEqual(1, first.result(), "first result");
        h.assertTrue(near.isRemoved(), "the nearer NPC was deleted");
        h.assertFalse(far.isRemoved(), "the farther NPC is still there");
        var second = run(h, source(), "noppes npc CmdNear delete");
        h.assertValueEqual(1, second.result(), "second result");
        h.assertTrue(far.isRemoved(), "the other NPC was deleted by the second run");
        h.succeed();
    }

    private static void npcUnknownNameFails(GameTestHelper h) {
        var run = run(h, source(), "noppes npc CmdNobody reset");
        h.assertValueEqual("Npc \"CmdNobody\" was not found", run.error(), "error");
        h.assertValueEqual(-1, run.result(), "result");
        h.succeed();
    }

    private static void npcResetRestoresHealth(GameTestHelper h) {
        var npc = spawnNamed(h, "CmdReset", 3);
        var pig = h.spawn(EntityType.PIG, CENTER.east(6));
        npc.setHealth(5f);
        npc.setTarget(pig);
        h.assertTrue(npc.getTarget() == pig, "the NPC starts with a target");
        var run = run(h, source(), "noppes npc CmdReset reset");
        h.assertValueEqual(1, run.result(), "result");
        h.assertValueEqual(npc.getMaxHealth(), npc.getHealth(), "health is max again");
        h.assertTrue(npc.getTarget() == null, "the target is gone");
        npc.discard();
        pig.discard();
        h.succeed();
    }

    private static void npcCommandNeedsGamemaster(GameTestHelper h) {
        var npc = spawnNamed(h, "CmdPerm", 3);
        var denied = run(h, source(), "noppes npc CmdPerm delete", LevelBasedPermissionSet.ALL);
        h.assertTrue(denied.error() != null, "delete is refused at level 0");
        h.assertFalse(npc.isRemoved(), "the NPC is still there");

        var help = run(h, source(), "noppes help", LevelBasedPermissionSet.ALL);
        h.assertValueEqual(1, help.result(), "help works at level 0");
        h.assertTrue(help.messages().contains("------Noppes Commands------"), "help header: " + help.messages());
        h.assertFalse(help.messages().stream().anyMatch(m -> m.startsWith("npc:")), "no npc line at level 0");

        var gm = run(h, source(), "noppes help");
        h.assertTrue(gm.messages().contains("npc: NPC operation"), "npc line at gamemaster: " + gm.messages());
        npc.discard();
        h.succeed();
    }

    /**
     * {@code Commands.sendCommands} packs every argument node with {@code ArgumentTypeInfos.unpack}, which
     * throws for an argument type nobody registered. Mock players never get the packet, so check the tree.
     */
    private static void commandTreeCanBeSyncedToClients(GameTestHelper h) {
        var root = h.getLevel().getServer().getCommands().getDispatcher().getRoot();
        List<String> bad = new ArrayList<>();
        collectUnsyncable(root.getChild("noppes"), bad);
        h.assertTrue(root.getChild("noppes") != null, "/noppes is registered");
        h.assertTrue(bad.isEmpty(), "argument types the client cannot be told about: " + bad);
        h.succeed();
    }

    private static void collectUnsyncable(com.mojang.brigadier.tree.CommandNode<CommandSourceStack> node, List<String> bad) {
        if (node instanceof com.mojang.brigadier.tree.ArgumentCommandNode<CommandSourceStack, ?> arg) {
            try {
                net.minecraft.commands.synchronization.ArgumentTypeInfos.unpack(arg.getType());
            } catch (IllegalArgumentException e) {
                bad.add(arg.getName() + " " + arg.getType().getClass());
            }
        }
        for (var child : node.getChildren()) {
            collectUnsyncable(child, bad);
        }
    }

    private static void helpListsNpcSubcommands(GameTestHelper h) {
        var run = run(h, source(), "noppes help npc");
        h.assertValueEqual(1, run.result(), "result");
        for (String line : List.of("create: Creates an NPC", "delete: Delete an NPC", "reset: Resets the npc",
                "home: Set Home (respawn place)", "name: Set NPC name")) {
            h.assertTrue(run.messages().contains(line), "help npc lists '" + line + "': " + run.messages());
        }
        var unknown = run(h, source(), "noppes help nope");
        h.assertValueEqual("Unknown command nope", unknown.error(), "error");
        h.succeed();
    }

    private static void npcHomeSetsStartPos(GameTestHelper h) {
        var npc = spawnNamed(h, "CmdHomeA", 0);
        var target = h.absolutePos(CENTER.east(5));
        var run = run(h, source(), "noppes npc CmdHomeA home " + target.getX() + " " + target.getY() + " " + target.getZ());
        h.assertValueEqual(1, run.result(), "result");
        h.assertValueEqual(target, npc.ai.getStartPos(), "start pos from coordinates");
        h.assertValueEqual("minecraft:overworld", npc.getHomeDimension(), "home dimension");

        var from = run(h, NpcCombatGameTests.offset(-3, 0), "noppes npc CmdHomeA home");
        h.assertValueEqual(1, from.result(), "result without coordinates");
        h.assertValueEqual(h.absolutePos(CENTER.west(3)), npc.ai.getStartPos(), "start pos is the source's block");
        npc.discard();
        h.succeed();
    }

    private static void npcHomeMovesNpcHome(GameTestHelper h) {
        var npc = spawnNamed(h, "CmdHomeB", 0);
        var target = h.absolutePos(CENTER.east(6));
        var run = run(h, source(), "noppes npc CmdHomeB home " + target.getX() + " " + target.getY() + " " + target.getZ());
        h.assertValueEqual(1, run.result(), "result");
        h.succeedWhen(() -> {
            h.assertTrue(npc.isVeryNearAssignedPlace(), "walked to the new home: " + npc.position());
            npc.discard();
        });
    }

    private static void npcHomeReplacesForeignHomeDimension(GameTestHelper h) {
        var npc = spawnNamed(h, "CmdHomeC", 0);
        npc.setHomeDimension("minecraft:the_nether");
        var run = run(h, source(), "noppes npc CmdHomeC home");
        h.assertValueEqual(1, run.result(), "result");
        h.assertValueEqual("minecraft:overworld", npc.getHomeDimension(), "home dimension replaced");
        h.runAfterDelay(40, () -> {
            h.assertTrue(!npc.isRemoved() && npc.level() == h.getLevel(), "still in the test level");
            npc.discard();
            h.succeed();
        });
    }

    private static void npcNameSetsDisplayName(GameTestHelper h) {
        var npc = spawnNamed(h, "CmdName", 0);
        var run = run(h, source(), "noppes npc CmdName name Gate Guard");
        h.assertValueEqual(1, run.result(), "result");
        h.assertValueEqual("Gate Guard", npc.display.getName(), "display name keeps the space");
        var again = run(h, source(), "noppes npc Gate_Guard name CmdName2");
        h.assertValueEqual(1, again.result(), "renamed through the new name");
        h.assertValueEqual("CmdName2", npc.display.getName(), "second name");
        npc.discard();
        h.succeed();
    }
}
