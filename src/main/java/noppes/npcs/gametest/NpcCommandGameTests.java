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
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.faction.Faction;
import noppes.npcs.faction.FactionChecks;
import noppes.npcs.faction.FactionRegistry;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.registry.NpcEntities;
import org.jspecify.annotations.Nullable;

/**
 * GameTests for the {@code /noppes} command (stage 2d-1), run in the combat arena. Tests share one
 * level and run in parallel, so every NPC a command looks up has a name unique to its test.
 */
public final class NpcCommandGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** Tests that set the server-wide freeze flag: they run in their own environment, so no other test runs meanwhile. */
    static final DeferredRegister<Consumer<GameTestHelper>> FROZEN =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    /** Tests that need more than the arena's 400 ticks. */
    static final DeferredRegister<Consumer<GameTestHelper>> LONG =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    static {
        LONG.register("data_merge_moving_state_wanders", () -> NpcCommandGameTests::dataMergeMovingStateWanders);
        FUNCTIONS.register("data_merge_movement_type_flies", () -> NpcCommandGameTests::dataMergeMovementTypeFlies);
        FUNCTIONS.register("summon_with_ai_nbt_flies", () -> NpcCommandGameTests::summonWithAiNbtFlies);
        FUNCTIONS.register("data_merge_keeps_health_and_home", () -> NpcCommandGameTests::dataMergeKeepsHealthAndHome);
        FUNCTIONS.register("exit_configured_npc_fights", () -> NpcCommandGameTests::exitConfiguredNpcFights);
        FUNCTIONS.register("exit_configured_npc_round_trip", () -> NpcCommandGameTests::exitConfiguredNpcRoundTrip);
        FROZEN.register("freeze_stops_ai_and_damage", () -> NpcCommandGameTests::freezeStopsAiAndDamage);
        FUNCTIONS.register("npc_create_spawns_named_npc_centred", () -> NpcCommandGameTests::npcCreateSpawnsNamedNpcCentred);
        FUNCTIONS.register("npc_name_with_underscore_is_found", () -> NpcCommandGameTests::npcNameWithUnderscoreIsFound);
        FUNCTIONS.register("npc_name_completions_use_underscores", () -> NpcCommandGameTests::npcNameCompletionsUseUnderscores);
        FUNCTIONS.register("slay_completes_last_word", () -> NpcCommandGameTests::slayCompletesLastWord);
        FUNCTIONS.register("help_completes_command_names", () -> NpcCommandGameTests::helpCompletesCommandNames);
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
        FUNCTIONS.register("faction_add_subtract_set_reset_drop", () -> NpcCommandGameTests::factionAddSubtractSetResetDrop);
        FUNCTIONS.register("faction_by_id_or_name", () -> NpcCommandGameTests::factionByIdOrName);
        FUNCTIONS.register("faction_points_change_npc_attitude", () -> NpcCommandGameTests::factionPointsChangeNpcAttitude);
        FUNCTIONS.register("slay_mobs_spares_animals_players_npcs", () -> NpcCommandGameTests::slayMobsSparesAnimalsPlayersNpcs);
        FUNCTIONS.register("slay_animals_spares_tame_and_horses", () -> NpcCommandGameTests::slayAnimalsSparesTameAndHorses);
        FUNCTIONS.register("slay_npcs_and_type_ids", () -> NpcCommandGameTests::slayNpcsAndTypeIds);
        FUNCTIONS.register("slay_items_and_orbs", () -> NpcCommandGameTests::slayItemsAndOrbs);
        FUNCTIONS.register("slay_unknown_type_removes_nothing", () -> NpcCommandGameTests::slayUnknownTypeRemovesNothing);
        FUNCTIONS.register("slay_spares_entities_outside_range", () -> NpcCommandGameTests::slaySparesEntitiesOutsideRange);
        FUNCTIONS.register("slay_all_spares_armor_stands", () -> NpcCommandGameTests::slayAllSparesArmorStands);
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
        var source = sourceStack(h, rel, permissions, recorder);
        try {
            int result = level.getServer().getCommands().getDispatcher().execute(command, source);
            return new CommandRun(result, messages, null);
        } catch (CommandSyntaxException e) {
            return new CommandRun(-1, messages, e.getRawMessage().getString());
        }
    }

    private static CommandSourceStack sourceStack(GameTestHelper h, Vec3 rel, PermissionSet permissions, CommandSource output) {
        var level = h.getLevel();
        return new CommandSourceStack(output, h.absoluteVec(rel), Vec2.ZERO, level, permissions,
                "test", Component.literal("test"), level.getServer(), null);
    }

    /** The completions the dispatcher offers for {@code command} typed by a source at {@code rel}. */
    static List<String> complete(GameTestHelper h, Vec3 rel, String command, PermissionSet permissions) {
        var source = sourceStack(h, rel, permissions, CommandSource.NULL);
        var dispatcher = h.getLevel().getServer().getCommands().getDispatcher();
        return dispatcher.getCompletionSuggestions(dispatcher.parse(command, source)).join().getList().stream()
                .map(com.mojang.brigadier.suggestion.Suggestion::getText).toList();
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

    private static void npcNameWithUnderscoreIsFound(GameTestHelper h) {
        var created = run(h, source(), "noppes npc CmdUnd_A create");
        h.assertValueEqual(1, created.result(), "create result: " + created.error());
        var found = named(h, "CmdUnd_A");
        try {
            h.assertValueEqual(1, found.size(), "one NPC named 'CmdUnd_A'");
            var deleted = run(h, source(), "noppes npc CmdUnd_A delete");
            h.assertValueEqual(1, deleted.result(), "delete result: " + deleted.error());
            h.assertTrue(found.get(0).isRemoved(), "the NPC with the underscore was deleted");
        } finally {
            found.forEach(EntityCustomNpc::discard);
        }
        h.succeed();
    }

    private static void npcNameCompletionsUseUnderscores(GameTestHelper h) {
        var spaced = spawnNamed(h, "CmdSug Bob", 3);
        var mixed = spawnNamed(h, "CmdSug_Al Cy", 4);
        try {
            var names = complete(h, source(), "noppes npc CmdSug", LevelBasedPermissionSet.GAMEMASTER);
            h.assertTrue(names.contains("CmdSug_Bob"), "spaces written as underscores: " + names);
            var quoted = complete(h, source(), "noppes npc \"CmdSug", LevelBasedPermissionSet.GAMEMASTER);
            h.assertTrue(quoted.contains("\"CmdSug_Al Cy\""), "a name an underscore cannot spell is offered quoted: " + quoted);
            h.assertFalse(names.contains("CmdSug Bob"), "never the raw spaced name: " + names);
        } finally {
            spaced.discard();
            mixed.discard();
        }
        h.succeed();
    }

    private static void slayCompletesLastWord(GameTestHelper h) {
        var last = complete(h, source(), "noppes slay mobs an", LevelBasedPermissionSet.GAMEMASTER);
        h.assertTrue(last.contains("animals"), "last word completed: " + last);
        h.assertFalse(last.contains("mobs"), "earlier words are not completed again: " + last);
        var empty = complete(h, source(), "noppes slay mobs ", LevelBasedPermissionSet.GAMEMASTER);
        h.assertTrue(empty.contains("animals") && empty.contains("npcs"), "types after a space: " + empty);
        h.succeed();
    }

    private static void helpCompletesCommandNames(GameTestHelper h) {
        var gm = complete(h, source(), "noppes help n", LevelBasedPermissionSet.GAMEMASTER);
        h.assertTrue(gm.contains("npc"), "npc offered to a gamemaster: " + gm);
        h.assertFalse(gm.contains("slay"), "only matching names: " + gm);
        var player = complete(h, source(), "noppes help n", LevelBasedPermissionSet.ALL);
        h.assertTrue(player.isEmpty(), "nothing offered below gamemaster: " + player);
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

    /** A selector that picks only this mock player: a UUID selector counts as entities, which players() refuses. */
    private static String target(ServerPlayer player, String tag) {
        player.addTag(tag);
        return "@a[tag=" + tag + "]";
    }

    private static void factionStep(GameTestHelper h, String id, String args, int expectedPoints, Faction faction,
                                    ServerPlayer player, String expectedMessage) {
        var run = run(h, source(), "noppes faction " + id + " " + args);
        h.assertValueEqual(1, run.result(), "result of '" + args + "'");
        h.assertValueEqual(1, run.messages().size(), "one reply for '" + args + "': " + run.messages());
        h.assertValueEqual(expectedMessage, run.messages().get(0), "reply for '" + args + "'");
        h.assertValueEqual(expectedPoints, player.getData(NpcAttachments.FACTION_POINTS).get(faction), "points after '" + args + "'");
    }

    private static void factionAddSubtractSetResetDrop(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        try {
            var faction = FactionRegistry.get(h.getLevel().getServer()).get(1);
            var id = target(player, "FacA");
            String name = player.getName().getString();
            String tail = "\" Faction ID: 1";
            factionStep(h, id, "1 add 50", 1050, faction, player, "50 points added to player \"" + name + tail);
            factionStep(h, id, "1 subtract 100", 950, faction, player, "100 points subtracted from player \"" + name + tail);
            factionStep(h, id, "1 subtract 5000", 0, faction, player, "5000 points subtracted from player \"" + name + tail);
            factionStep(h, id, "1 set 300", 300, faction, player, "Player \"" + name + tail + " set to 300");
            factionStep(h, id, "1 set -5", 0, faction, player, "Player \"" + name + tail + " set to 0");
            factionStep(h, id, "1 reset", 1000, faction, player, "Player \"" + name + tail + " reset to 1000");
            run(h, source(), "noppes faction " + id + " 1 set 7");
            h.assertValueEqual(7, player.getData(NpcAttachments.FACTION_POINTS).get(faction), "set 7");
            var drop = run(h, source(), "noppes faction " + id + " 1 drop");
            h.assertValueEqual(1, drop.result(), "drop result");
            h.assertValueEqual(List.of("Player \"" + name + "\" has Faction ID: 1 removed"), drop.messages(), "drop reply");
            h.assertValueEqual(1000, player.getData(NpcAttachments.FACTION_POINTS).get(faction), "dropped reads the default");
        } finally {
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    private static void factionByIdOrName(GameTestHelper h) {
        var registry = FactionRegistry.get(h.getLevel().getServer());
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        try {
            registry.put(new Faction(7, "2", 0, 123));
            registry.put(new Faction(8, "Blue Guard", 0, 456));
            var id = target(player, "FacB");
            var byId = run(h, source(), "noppes faction " + id + " \"2\" reset");
            h.assertValueEqual(1, byId.result(), "id result: " + byId.error());
            h.assertTrue(byId.messages().get(0).contains("Faction ID: 2 reset to 0"), "the id wins over the name: " + byId.messages());
            var byName = run(h, source(), "noppes faction " + id + " \"blue guard\" reset");
            h.assertValueEqual(1, byName.result(), "name result: " + byName.error());
            h.assertTrue(byName.messages().get(0).contains("Faction ID: 8 reset to 456"), "name ignoring case: " + byName.messages());
            var unknown = run(h, source(), "noppes faction " + id + " nope reset");
            h.assertValueEqual("Unknown FactionID \"nope\"", unknown.error(), "error");
            h.assertValueEqual(-1, unknown.result(), "result");
        } finally {
            registry.remove(7);
            registry.remove(8);
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    /**
     * Like {@code GameTestHelper.makeMockServerPlayerInLevel}, whose player is hardwired to creative (and
     * so is never aggressed by a faction); this one is a survival player.
     */
    static ServerPlayer survivalServerPlayer(GameTestHelper h) {
        return survivalServerPlayer(h, "test-survival-player");
    }

    /** A survival player with this name (unique per test when commands address it by name). */
    static ServerPlayer survivalServerPlayer(GameTestHelper h, String name) {
        return survivalServerPlayer(h, name, message -> {});
    }

    /** A survival player with this name that hands every system message it is sent to {@code messages}. */
    static ServerPlayer survivalServerPlayer(GameTestHelper h, String name,
            java.util.function.Consumer<net.minecraft.network.chat.Component> messages) {
        return survivalServerPlayer(h, name, java.util.UUID.randomUUID(), messages);
    }

    /** A survival player with this name and UUID (logging in fires {@code PlayerLoggedInEvent}). */
    static ServerPlayer survivalServerPlayer(GameTestHelper h, String name, java.util.UUID uuid,
            java.util.function.Consumer<net.minecraft.network.chat.Component> messages) {
        return survivalServerPlayer(h, name, uuid, messages, false);
    }

    /**
     * A survival player logging in again: as {@link #survivalServerPlayer(GameTestHelper, String, java.util.UUID,
     * java.util.function.Consumer)}, with the player file saved at their last logout loaded first, as the vanilla
     * {@code PrepareSpawnTask} does (the mock login skips it).
     */
    static ServerPlayer returningSurvivalPlayer(GameTestHelper h, String name, java.util.UUID uuid,
            java.util.function.Consumer<net.minecraft.network.chat.Component> messages) {
        return survivalServerPlayer(h, name, uuid, messages, true);
    }

    /** A survival player with game master permission (tools: cloner, pather, teleporter). */
    static ServerPlayer gamemasterSurvivalPlayer(GameTestHelper h, String name,
            java.util.function.Consumer<net.minecraft.network.chat.Component> messages) {
        return survivalServerPlayer(h, name, java.util.UUID.randomUUID(), messages, false, LevelBasedPermissionSet.GAMEMASTER);
    }

    private static ServerPlayer survivalServerPlayer(GameTestHelper h, String name, java.util.UUID uuid,
            java.util.function.Consumer<net.minecraft.network.chat.Component> messages, boolean loadSaved) {
        return survivalServerPlayer(h, name, uuid, messages, loadSaved, null);
    }

    private static ServerPlayer survivalServerPlayer(GameTestHelper h, String name, java.util.UUID uuid,
            java.util.function.Consumer<net.minecraft.network.chat.Component> messages, boolean loadSaved,
            PermissionSet permissions) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(uuid, name), false);
        var player = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public net.minecraft.world.level.GameType gameMode() {
                return net.minecraft.world.level.GameType.SURVIVAL;
            }

            @Override
            public PermissionSet permissions() {
                return permissions != null ? permissions : super.permissions();
            }

            @Override
            public void sendSystemMessage(net.minecraft.network.chat.Component message, boolean overlay) {
                messages.accept(message);
                super.sendSystemMessage(message, overlay);
            }
        };
        var server = h.getLevel().getServer();
        if (loadSaved) {
            server.getPlayerList().loadPlayerData(player.nameAndId())
                    .map(tag -> net.minecraft.world.level.storage.TagValueInput.create(
                            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), tag))
                    .ifPresent(player::load);
        }
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void factionPointsChangeNpcAttitude(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 3, 0);
        ServerPlayer player = survivalServerPlayer(h);
        try {
            npc.advanced.setFactionId(1);
            var id = target(player, "FacC");
            var set = run(h, source(), "noppes faction " + id + " 1 set 0");
            h.assertValueEqual(1, set.result(), "set result: " + set.error());
            h.assertTrue(FactionChecks.isAggressiveToPlayer(npc.getFaction(), player), "aggressive at 0 points");
            run(h, source(), "noppes faction " + id + " 1 reset");
            h.assertFalse(FactionChecks.isAggressiveToPlayer(npc.getFaction(), player), "not aggressive at the default");
        } finally {
            npc.discard();
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    // ---- slay: entities sit within 4 blocks of the centre; the range is 6 to 8 (at most 12) so tests in
    // the shared level never reach each other's entities.

    private static <T extends net.minecraft.world.entity.Entity> T spawnAt(GameTestHelper h, EntityType<T> type, double dx, double dy, double dz) {
        return h.spawn(type, NpcCombatGameTests.offset(dx, dz).add(0, dy, 0));
    }

    private static void slayMobsSparesAnimalsPlayersNpcs(GameTestHelper h) {
        var zombie = spawnAt(h, EntityType.ZOMBIE, 3, 0, 0);
        var ghast = spawnAt(h, EntityType.GHAST, -4, 2, 0);
        var pig = spawnAt(h, EntityType.PIG, 2, 0, 0);
        var npc = NpcCombatGameTests.npc(h, -2, 0);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setPos(h.absoluteVec(NpcCombatGameTests.offset(0, 3)));
        try {
            var run = run(h, source(), "noppes slay mobs 8");
            h.assertValueEqual(2, run.result(), "result: " + run.error());
            h.assertValueEqual(List.of("2 entities deleted"), run.messages(), "messages");
            h.assertTrue(zombie.isRemoved(), "zombie removed");
            h.assertTrue(ghast.isRemoved(), "ghast removed");
            h.assertFalse(pig.isRemoved(), "pig stays");
            h.assertFalse(npc.isRemoved(), "npc stays");
            h.assertFalse(player.isRemoved(), "player stays");
        } finally {
            pig.discard();
            npc.discard();
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    private static void slayAnimalsSparesTameAndHorses(GameTestHelper h) {
        var pig = spawnAt(h, EntityType.PIG, 2, 0, 0);
        var wolf = spawnAt(h, EntityType.WOLF, -2, 0, 0);
        var horse = spawnAt(h, EntityType.HORSE, 0, 0, 3);
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        try {
            wolf.tame(player);
            var run = run(h, source(), "noppes slay animals 8");
            h.assertValueEqual(1, run.result(), "result: " + run.error());
            h.assertTrue(pig.isRemoved(), "pig removed");
            h.assertFalse(wolf.isRemoved(), "tame wolf stays");
            h.assertFalse(horse.isRemoved(), "horse stays");
        } finally {
            wolf.discard();
            horse.discard();
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    private static void slayNpcsAndTypeIds(GameTestHelper h) {
        var a = NpcCombatGameTests.npc(h, 2, 0);
        var b = NpcCombatGameTests.npc(h, 4, 0);
        var cow = spawnAt(h, EntityType.COW, -2, 0, 0);
        var byId = run(h, source(), "noppes slay cow 8");
        h.assertValueEqual(1, byId.result(), "cow result: " + byId.error());
        h.assertTrue(cow.isRemoved(), "cow removed");
        h.assertFalse(a.isRemoved() || b.isRemoved(), "npcs stay without 'npcs'");
        var npcs = run(h, source(), "noppes slay npcs 8");
        h.assertValueEqual(2, npcs.result(), "npcs result: " + npcs.error());
        h.assertTrue(a.isRemoved() && b.isRemoved(), "both npcs removed");
        h.succeed();
    }

    private static void slayItemsAndOrbs(GameTestHelper h) {
        var item = spawnAt(h, EntityType.ITEM, 2, 0, 0);
        item.setItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE));
        var orb = spawnAt(h, EntityType.EXPERIENCE_ORB, 2, 0, 1);
        var run = run(h, source(), "noppes slay items xporbs 8");
        h.assertValueEqual(2, run.result(), "result: " + run.error());
        h.assertTrue(item.isRemoved(), "item removed");
        h.assertTrue(orb.isRemoved(), "orb removed");
        h.succeed();
    }

    private static void slayUnknownTypeRemovesNothing(GameTestHelper h) {
        var zombie = spawnAt(h, EntityType.ZOMBIE, 2, 0, 0);
        var run = run(h, source(), "noppes slay zombi 8");
        h.assertValueEqual("Unknown type zombi", run.error(), "error");
        h.assertFalse(zombie.isRemoved(), "zombie stays");
        zombie.discard();
        h.succeed();
    }

    private static void slaySparesEntitiesOutsideRange(GameTestHelper h) {
        var near = spawnAt(h, EntityType.ZOMBIE, 3, 0, 0);
        var far = spawnAt(h, EntityType.ZOMBIE, 12, 0, 0);
        var run = run(h, source(), "noppes slay zombie 6");
        h.assertValueEqual(1, run.result(), "result: " + run.error());
        h.assertTrue(near.isRemoved(), "near removed");
        h.assertFalse(far.isRemoved(), "far stays");
        far.discard();
        h.succeed();
    }

    private static void slayAllSparesArmorStands(GameTestHelper h) {
        var stand = spawnAt(h, EntityType.ARMOR_STAND, 2, 0, 0);
        var zombie = spawnAt(h, EntityType.ZOMBIE, -2, 0, 0);
        try {
            var all = run(h, source(), "noppes slay all 8");
            h.assertValueEqual(1, all.result(), "all result: " + all.error());
            h.assertTrue(zombie.isRemoved(), "zombie removed");
            h.assertFalse(stand.isRemoved(), "armor stand stays under 'all'");
            var byId = run(h, source(), "noppes slay armor_stand 8");
            h.assertValueEqual(1, byId.result(), "id result: " + byId.error());
            h.assertTrue(stand.isRemoved(), "armor stand removed by explicit id");
        } finally {
            stand.discard();
            zombie.discard();
        }
        h.succeed();
    }

    private static boolean moved(EntityCustomNpc npc, Vec3 from) {
        return npc.position().distanceTo(from) > 0.01;
    }

    /**
     * The freeze flag is server-wide and this test is alone in its batch. Every result is computed first and
     * the flag is cleared before anything is asserted, so a failure cannot leave NPCs frozen.
     */
    private static void freezeStopsAiAndDamage(GameTestHelper h) {
        var wanderer = NpcMovementGameTests.wanderer(h, 0, 0, 6);
        var high = h.spawn(NpcEntities.CUSTOM_NPC.get(), NpcCombatGameTests.offset(4, 0).add(0, 3, 0));
        high.ai.setReturnToStart(false);
        // Killed (1 s respawn) just before the freeze: a frozen window longer than that must not respawn it.
        var victim = NpcCombatGameTests.npc(h, -4, 0);
        victim.stats.setRespawnTime(1);
        var freeze = new CommandRun[1];
        var wandererAt = new Vec3[1];
        var highAt = new Vec3[1];
        var results = new Object[6];
        var killedAt = new long[1];
        h.runAfterDelay(5, () -> {
            killedAt[0] = System.currentTimeMillis();
            victim.hurtServer(h.getLevel(), victim.damageSources().generic(), 1000f);
            freeze[0] = run(h, source(), "noppes config freezenpcs true");
            wandererAt[0] = wanderer.position();
            highAt[0] = high.position();
        });
        h.runAfterDelay(30, () -> {
            // Respawn time is wall-clock and the test server ticks faster than 20 per second: let the
            // frozen window really outlast the 1 s respawn time (the 30 ticks after this still run frozen).
            try {
                Thread.sleep(Math.max(0L, killedAt[0] + 1200L - System.currentTimeMillis()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        h.runAfterDelay(60, () -> {
            try {
                results[0] = moved(wanderer, wandererAt[0]);
                results[1] = moved(high, highAt[0]);
                results[2] = wanderer.hurtServer(h.getLevel(), h.getLevel().damageSources().generic(), 5);
                results[5] = victim.isDeadOrDying();
            } finally {
                results[3] = run(h, source(), "noppes config freezenpcs false");
            }
            results[4] = run(h, source(), "noppes config freezenpcs");
        });
        var fell = new Object[2];
        h.runAfterDelay(61, () -> {
            run(h, source(), "noppes config freezenpcs true");
            try {
                fell[0] = high.hurtServer(h.getLevel(), h.getLevel().damageSources().fellOutOfWorld(), 5);
            } finally {
                run(h, source(), "noppes config freezenpcs false");
            }
        });
        h.runAfterDelay(100, () -> {
            CustomNpcs.freezeNpcs = false; // never leave the flag set, whatever failed above
            double feet = high.getY() - h.absoluteVec(NpcCombatGameTests.offset(4, 0)).y;
            boolean respawned = !victim.isDeadOrDying() && !victim.isKilled();
            wanderer.discard();
            high.discard();
            victim.discard();
            h.assertValueEqual(true, results[5], "killed NPC stays dead through a frozen window longer than its respawn time");
            h.assertTrue(respawned, "the killed NPC respawns after unfreezing");
            h.assertValueEqual(1, freeze[0].result(), "freeze result: " + freeze[0].error());
            h.assertValueEqual("FrozenNPCs is now true", freeze[0].messages().get(0), "freeze reply");
            h.assertValueEqual(false, results[0], "wanderer moved while frozen");
            h.assertValueEqual(false, results[1], "high NPC moved while frozen");
            h.assertValueEqual(false, results[2], "generic damage while frozen");
            h.assertValueEqual("FrozenNPCs is now false", ((CommandRun) results[3]).messages().get(0), "unfreeze reply");
            h.assertValueEqual("Frozen NPCs: false", ((CommandRun) results[4]).messages().get(0), "query reply");
            h.assertValueEqual(true, fell[0], "void damage while frozen");
            h.assertTrue(feet <= 0.1, "the high NPC fell after unfreezing, feet at rel " + feet);
            h.succeed();
        });
    }

    // ---- Stage 2 exit: an NPC placed like the wand does, configured by command and by NBT.

    /** An NPC placed the way the wand places it: standing on the block under the arena centre. */
    private static EntityCustomNpc wandNpc(GameTestHelper h) {
        return noppes.npcs.entity.NpcSpawner.spawnAt(h.getLevel(), h.absolutePos(CENTER).below(), 0f);
    }

    private static CommandRun merge(GameTestHelper h, EntityCustomNpc npc, String nbt) {
        var run = run(h, h.relativeVec(npc.position()), "data merge entity " + npc.getStringUUID() + " " + nbt);
        h.assertTrue(run.error() == null, "data merge " + nbt + ": " + run.error());
        return run;
    }

    private static void dataMergeMovingStateWanders(GameTestHelper h) {
        var npc = wandNpc(h);
        Vec3 start = npc.position();
        double[] max = {0};
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (tick == 5) {
                merge(h, npc, "{MovingState:1,WalkingRange:5,MovingPause:0b}");
            }
            if (tick >= 10) {
                double dx = npc.getX() - start.x;
                double dz = npc.getZ() - start.z;
                double d = Math.sqrt(dx * dx + dz * dz);
                max[0] = Math.max(max[0], d);
                h.assertTrue(d <= 6.5, "stays within 6.5 blocks of its start: " + d);
            }
        });
        h.runAfterDelay(1200, () -> {
            npc.discard();
            h.assertTrue(max[0] > 1.5, "wandered off its spot: " + max[0]);
            h.succeed();
        });
    }

    private static void dataMergeMovementTypeFlies(GameTestHelper h) {
        var npc = wandNpc(h);
        h.runAfterDelay(5, () -> merge(h, npc, "{MovementType:1}"));
        h.runAfterDelay(8, () -> {
            boolean flies = npc.getNavigation() instanceof noppes.npcs.ai.control.NpcFlyingNavigation;
            npc.discard();
            h.assertTrue(flies, "flying navigation after the merge");
            h.succeed();
        });
    }

    private static void summonWithAiNbtFlies(GameTestHelper h) {
        var run = run(h, source(), "summon customnpcs:customnpc ~ ~3 ~ {MovementType:1,ReturnToStart:0b}");
        h.assertValueEqual(1, run.result(), "summon result: " + run.error());
        var found = h.getLevel().getEntitiesOfClass(EntityCustomNpc.class, AABB.ofSize(h.absoluteVec(source()), 6, 12, 6));
        h.assertValueEqual(1, found.size(), "one summoned NPC");
        var npc = found.get(0);
        double baseY = h.absoluteVec(source()).y;
        for (int t = 20; t <= 100; t++) {
            int tick = t;
            h.runAfterDelay(t, () -> h.assertTrue(npc.getY() - baseY >= 2.5, "still airborne at tick " + tick + ": rel y " + (npc.getY() - baseY)));
        }
        h.runAfterDelay(101, () -> {
            npc.discard();
            h.succeed();
        });
    }

    private static void dataMergeKeepsHealthAndHome(GameTestHelper h) {
        var npc = NpcCombatGameTests.npc(h, 0, 0);
        var home = h.absolutePos(CENTER.east(3));
        npc.ai.setStartPos(home);
        npc.setHealth(8f);
        h.assertValueEqual(20f, npc.getMaxHealth(), "max health");
        merge(h, npc, "{AggroRange:20}");
        float health = npc.getHealth();
        var start = npc.ai.getStartPos();
        int aggro = npc.stats.getAggroRange();
        npc.discard();
        h.assertValueEqual(8f, health, "health kept");
        h.assertValueEqual(home, start, "start pos kept");
        h.assertValueEqual(20, aggro, "aggro range merged");
        h.succeed();
    }

    /** The configuration both exit tests use: renamed, homed, and made hostile by command and by NBT. */
    private static EntityCustomNpc configureExitNpc(GameTestHelper h, String name) {
        var npc = wandNpc(h);
        String old = npc.display.getName().replace(' ', '_');
        Vec3 at = h.relativeVec(npc.position());
        h.assertValueEqual(1, run(h, at, "noppes npc " + old + " name " + name).result(), "rename");
        h.assertValueEqual(1, run(h, at, "noppes npc " + name + " home ~ ~ ~").result(), "home");
        merge(h, npc, "{FactionID:2,ChanceBlockDamage:0f}");
        return npc;
    }

    private static void exitConfiguredNpcFights(GameTestHelper h) {
        var npc = configureExitNpc(h, "ExitGuardFight");
        var player = TestPlayer.spawn(h, net.minecraft.world.level.GameType.SURVIVAL, NpcCombatGameTests.offset(4, 0));
        h.succeedWhen(() -> {
            h.assertFalse(player.hits.isEmpty(), "the configured NPC hurt the survival player");
            player.discard();
            npc.discard();
        });
    }

    private static void exitConfiguredNpcRoundTrip(GameTestHelper h) {
        var npc = configureExitNpc(h, "ExitGuardTrip");
        merge(h, npc, "{MovingState:1}");
        var copy = NpcGameTests.loadNpc(h, NpcGameTests.saveNpc(h, npc));
        var start = npc.ai.getStartPos();
        npc.discard();
        h.assertValueEqual("ExitGuardTrip", copy.display.getName(), "name");
        h.assertTrue(start != null, "the home command set a start pos");
        h.assertValueEqual(start, copy.ai.getStartPos(), "start pos");
        h.assertValueEqual(1, copy.ai.getMovingType(), "MovingState");
        h.assertValueEqual(2, copy.advanced.getFactionId(), "faction");
        h.succeed();
    }
}
