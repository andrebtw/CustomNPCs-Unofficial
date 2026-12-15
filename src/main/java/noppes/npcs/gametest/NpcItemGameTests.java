package noppes.npcs.gametest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import noppes.npcs.items.ItemSoulstoneEmpty;
import noppes.npcs.items.ItemSoulstoneFilled;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.registries.DeferredRegister;
import noppes.npcs.CustomNpcs;
import noppes.npcs.blocks.BlockMailbox;
import noppes.npcs.blocks.BlockNpcRedstone;
import noppes.npcs.registry.NpcBlocks;
import noppes.npcs.registry.NpcComponents;
import noppes.npcs.registry.NpcItems;

/** GameTests for the tool items, soulstones and simple blocks (stage 2d-5), run in the combat arena. */
public final class NpcItemGameTests {

    static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, CustomNpcs.MODID);

    private static final BlockPos AT = new BlockPos(16, 1, 16);

    static {
        FUNCTIONS.register("items_and_blocks_registered", () -> NpcItemGameTests::itemsAndBlocksRegistered);
        FUNCTIONS.register("waypoint_breaks_into_itself", () -> NpcItemGameTests::waypointBreaksIntoItself);
        FUNCTIONS.register("border_is_unbreakable", () -> NpcItemGameTests::borderIsUnbreakable);
        FUNCTIONS.register("mailbox_keeps_type_when_broken", () -> NpcItemGameTests::mailboxKeepsTypeWhenBroken);
        FUNCTIONS.register("redstone_block_signal_follows_active", () -> NpcItemGameTests::redstoneBlockSignalFollowsActive);
        FUNCTIONS.register("store_animal_gives_filled_stone", () -> NpcItemGameTests::storeAnimalGivesFilledStone);
        FUNCTIONS.register("store_refuses_player_and_npc", () -> NpcItemGameTests::storeRefusesPlayerAndNpc);
        FUNCTIONS.register("store_refuses_someone_elses_pet", () -> NpcItemGameTests::storeRefusesSomeoneElsesPet);
        FUNCTIONS.register("tool_click_drops_target_only_for_gamemaster", () -> NpcItemGameTests::toolClickDropsTargetOnlyForGamemaster);
        FUNCTIONS.register("teleporter_denies_block_use", () -> NpcItemGameTests::teleporterDeniesBlockUse);
        FUNCTIONS.register("legacy_stone_without_entity_is_noted", () -> NpcItemGameTests::legacyStoneWithoutEntityIsNoted);
        FUNCTIONS.register("store_twice_gives_one_stone", () -> NpcItemGameTests::storeTwiceGivesOneStone);
        FUNCTIONS.register("store_leaves_rider_out", () -> NpcItemGameTests::storeLeavesRiderOut);
        FUNCTIONS.register("store_through_interact_event", () -> NpcItemGameTests::storeThroughInteractEvent);
        FUNCTIONS.register("creative_store_keeps_empty_stone", () -> NpcItemGameTests::creativeStoreKeepsEmptyStone);
        FUNCTIONS.register("release_spawns_with_new_uuid", () -> NpcItemGameTests::releaseSpawnsWithNewUuid);
        FUNCTIONS.register("release_npc_is_homed_on_the_spot", () -> NpcItemGameTests::releaseNpcIsHomedOnTheSpot);
        FUNCTIONS.register("release_failure_keeps_stone", () -> NpcItemGameTests::releaseFailureKeepsStone);
        FUNCTIONS.register("release_use_consumes_stone_in_survival", () -> NpcItemGameTests::releaseUseConsumesStone);
        FUNCTIONS.register("pather_registers_npc_once", () -> NpcItemGameTests::patherRegistersNpcOnce);
        FUNCTIONS.register("pather_sets_home_for_non_path_npc", () -> NpcItemGameTests::patherSetsHome);
        FUNCTIONS.register("pather_appends_points", () -> NpcItemGameTests::patherAppendsPoints);
        FUNCTIONS.register("pather_with_missing_npc_does_nothing", () -> NpcItemGameTests::patherWithMissingNpc);
        FUNCTIONS.register("pather_needs_gamemaster", () -> NpcItemGameTests::patherNeedsGamemaster);
        FUNCTIONS.register("cloner_summons_server_clone", () -> NpcItemGameTests::clonerSummonsServerClone);
        FUNCTIONS.register("cloner_summons_embedded_nbt", () -> NpcItemGameTests::clonerSummonsEmbeddedNbt);
        FUNCTIONS.register("cloner_missing_clone_keeps_settings", () -> NpcItemGameTests::clonerMissingCloneKeepsSettings);
        FUNCTIONS.register("cloner_without_sneak_does_nothing", () -> NpcItemGameTests::clonerWithoutSneakDoesNothing);
        FUNCTIONS.register("cloner_needs_gamemaster", () -> NpcItemGameTests::clonerNeedsGamemaster);
        FUNCTIONS.register("cloner_legacy_embedded_nbt_spawns_upgraded_npc", () -> NpcItemGameTests::clonerLegacyEmbeddedSpawns);
        FUNCTIONS.register("teleporter_jumps_to_looked_block", () -> NpcItemGameTests::teleporterJumpsToLookedBlock);
        FUNCTIONS.register("teleporter_swing_jumps_for_gamemaster_only", () -> NpcItemGameTests::teleporterSwingNeedsGamemaster);
        FUNCTIONS.register("teleporter_never_breaks_blocks", () -> NpcItemGameTests::teleporterNeverBreaksBlocks);
        FUNCTIONS.register("tools_claim_npc_click", () -> NpcItemGameTests::toolsClaimNpcClick);
        FUNCTIONS.register("legacy_soulstone_becomes_component", () -> NpcItemGameTests::legacySoulstoneBecomesComponent);
        FUNCTIONS.register("legacy_npc_soulstone_releases_upgraded_npc", () -> NpcItemGameTests::legacyNpcSoulstoneReleases);
        FUNCTIONS.register("legacy_cloner_and_pather_convert", () -> NpcItemGameTests::legacyClonerAndPatherConvert);
        FUNCTIONS.register("legacy_mailbox_type_and_bench_kept", () -> NpcItemGameTests::legacyMailboxTypeAndBenchKept);
        FUNCTIONS.register("unconvertible_tag_keeps_stack", () -> NpcItemGameTests::unconvertibleTagKeepsStack);
        FUNCTIONS.register("pather_without_uuid_keeps_tag_and_notes", () -> NpcItemGameTests::patherWithoutUuidKeepsTag);
        FUNCTIONS.register("legacy_items_survive_mail_import", () -> NpcItemGameTests::legacyItemsSurviveMailImport);
        FUNCTIONS.register("soulstone_newer_data_version_is_current", () -> NpcItemGameTests::soulstoneNewerDataVersionIsCurrent);
        FUNCTIONS.register("legacy_soulstone_with_unreadable_entity_releases_nothing",
                () -> NpcItemGameTests::legacyStoneWithUnreadableEntity);
    }

    private NpcItemGameTests() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(CustomNpcs.MODID, path);
    }

    private static void itemsAndBlocksRegistered(GameTestHelper h) {
        for (String item : new String[] {"npcmobcloner", "npcscripter", "npcmounter", "npcteleporter",
                "npcsoulstoneempty", "npcsoulstonefilled", "npcmovingpath", "npcwaypoint", "npcborder",
                "npcredstoneblock", "npcmailbox", "npccarpentybench"}) {
            h.assertTrue(BuiltInRegistries.ITEM.containsKey(id(item)), "item " + item);
        }
        for (String block : new String[] {"npcwaypoint", "npcborder", "npcredstoneblock", "npcmailbox",
                "npccarpentybench"}) {
            h.assertTrue(BuiltInRegistries.BLOCK.containsKey(id(block)), "block " + block);
        }
        for (String type : new String[] {"waypoint", "border", "redstone"}) {
            h.assertTrue(BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(id(type)), "block entity " + type);
        }
        for (String component : new String[] {"soulstone", "cloner_settings", "pather_target"}) {
            h.assertTrue(BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(id(component)), "component " + component);
        }
        h.assertTrue(NpcComponents.SOULSTONE.get().isTransient() == false, "soulstone persists");
        h.assertValueEqual(64, new ItemStack(NpcItems.SOULSTONE_EMPTY.get()).getMaxStackSize(), "empty stone stack");
        h.assertValueEqual(1, new ItemStack(NpcItems.SOULSTONE_FILLED.get()).getMaxStackSize(), "filled stone stack");
        h.assertValueEqual(1, new ItemStack(NpcItems.MOB_CLONER.get()).getMaxStackSize(), "cloner stack");
        h.assertTrue(NpcBlocks.WAYPOINT_BE.get().getValidBlocks().contains(NpcBlocks.WAYPOINT.get()), "waypoint valid");
        h.assertTrue(NpcBlocks.BORDER_BE.get().getValidBlocks().contains(NpcBlocks.BORDER.get()), "border valid");
        h.assertTrue(NpcBlocks.REDSTONE_BE.get().getValidBlocks().contains(NpcBlocks.REDSTONE.get()), "redstone valid");

        var level = h.getLevel();
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), true, level.registryAccess());
        var shown = NpcItems.TAB.get().getDisplayItems();
        for (Item item : new Item[] {NpcItems.NPC_WAND.get(), NpcItems.MOB_CLONER.get(), NpcItems.MOUNTER.get(),
                NpcItems.SCRIPTER.get(), NpcItems.TELEPORTER.get(), NpcItems.MOVING_PATH.get(),
                NpcItems.SOULSTONE_EMPTY.get(), NpcBlocks.WAYPOINT_ITEM.get(), NpcBlocks.BORDER_ITEM.get(),
                NpcBlocks.REDSTONE_ITEM.get(), NpcBlocks.MAILBOX_ITEM.get(), NpcBlocks.CARPENTRY_BENCH_ITEM.get()}) {
            h.assertTrue(shown.stream().anyMatch(s -> s.is(item)), "in the tab: " + item);
        }
        h.assertFalse(shown.stream().anyMatch(s -> s.is(NpcItems.SOULSTONE_FILLED.get())), "filled stone not in the tab");
        long types = shown.stream().filter(s -> s.is(NpcBlocks.MAILBOX_ITEM.get()))
                .map(s -> s.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).get(BlockMailbox.TYPE))
                .distinct().count();
        h.assertValueEqual(3L, types, "three mailbox looks in the tab");
        h.succeed();
    }

    private static void waypointBreaksIntoItself(GameTestHelper h) {
        BlockPos pos = new BlockPos(4, 1, 4);
        h.setBlock(pos, NpcBlocks.WAYPOINT.get().defaultBlockState());
        h.getLevel().destroyBlock(h.absolutePos(pos), true);
        h.assertTrue(h.getBlockState(pos).isAir(), "broken");
        h.assertTrue(dropsAround(h, pos).stream().anyMatch(s -> s.is(NpcBlocks.WAYPOINT_ITEM.get())), "drops itself");
        h.succeed();
    }

    private static void borderIsUnbreakable(GameTestHelper h) {
        BlockPos pos = new BlockPos(4, 1, 4);
        h.setBlock(pos, NpcBlocks.BORDER.get().defaultBlockState());
        BlockState state = h.getBlockState(pos);
        h.assertTrue(state.getDestroySpeed(h.getLevel(), h.absolutePos(pos)) < 0, "unbreakable");
        h.succeed();
    }

    private static void mailboxKeepsTypeWhenBroken(GameTestHelper h) {
        BlockPos pos = new BlockPos(4, 1, 4);
        h.setBlock(pos, NpcBlocks.MAILBOX.get().defaultBlockState().setValue(BlockMailbox.TYPE, 2));
        h.getLevel().destroyBlock(h.absolutePos(pos), true);
        ItemStack dropped = dropsAround(h, pos).stream().filter(s -> s.is(NpcBlocks.MAILBOX_ITEM.get())).findFirst()
                .orElseThrow(() -> h.assertionException("no mailbox dropped"));
        var state = dropped.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY);
        h.assertValueEqual("2", state.properties().get("type"), "dropped type");
        // The stack places the same look again.
        BlockState placed = state.apply(NpcBlocks.MAILBOX.get().defaultBlockState());
        h.assertValueEqual(2, placed.getValue(BlockMailbox.TYPE), "placed type");
        h.succeed();
    }

    private static void redstoneBlockSignalFollowsActive(GameTestHelper h) {
        BlockPos pos = new BlockPos(4, 1, 4);
        BlockPos lamp = pos.east();
        Block block = NpcBlocks.REDSTONE.get();
        h.setBlock(lamp, Blocks.REDSTONE_LAMP);
        h.setBlock(pos, block.defaultBlockState());
        var level = h.getLevel();
        BlockPos abs = h.absolutePos(pos);
        for (var dir : net.minecraft.core.Direction.values()) {
            h.assertValueEqual(0, level.getBlockState(abs).getSignal(level, abs, dir), "off signal " + dir);
            h.assertValueEqual(0, level.getBlockState(abs).getDirectSignal(level, abs, dir), "off direct " + dir);
        }
        h.assertFalse(h.getBlockState(lamp).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT), "lamp off");
        level.setBlock(abs, block.defaultBlockState().setValue(BlockNpcRedstone.ACTIVE, true), 3);
        for (var dir : net.minecraft.core.Direction.values()) {
            h.assertValueEqual(15, level.getBlockState(abs).getSignal(level, abs, dir), "on signal " + dir);
            h.assertValueEqual(15, level.getBlockState(abs).getDirectSignal(level, abs, dir), "on direct " + dir);
        }
        h.runAfterDelay(6, () -> {
            h.assertTrue(h.getBlockState(lamp).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT), "lamp lit");
            level.setBlock(abs, block.defaultBlockState(), 3);
            h.runAfterDelay(8, () -> {
                h.assertFalse(h.getBlockState(lamp).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT),
                        "lamp off again");
                h.succeed();
            });
        });
    }

    // ---- soulstones ----

    private static boolean sent(java.util.List<net.minecraft.network.chat.Component> messages, String key) {
        return messages.stream().anyMatch(c -> c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals(key));
    }

    private static int count(ServerPlayer player, Item item) {
        int n = 0;
        for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
            if (s.is(item)) {
                n += s.getCount();
            }
        }
        return n;
    }

    private static ItemStack firstOf(ServerPlayer player, Item item) {
        for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
            if (s.is(item)) {
                return s;
            }
        }
        return ItemStack.EMPTY;
    }

    private static ServerPlayer stoneHolder(GameTestHelper h, String name, int stones,
            java.util.List<net.minecraft.network.chat.Component> messages) {
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, name, messages::add);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(NpcItems.SOULSTONE_EMPTY.get(), stones));
        return player;
    }

    private static void storeAnimalGivesFilledStone(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = stoneHolder(h, "GtSoulStoreP", 2, messages);
        var pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(6, 1, 6));
        try {
            boolean stored = ItemSoulstoneEmpty.store(pig, player.getMainHandItem(), player);
            h.assertTrue(stored, "stored");
            h.assertTrue(pig.isRemoved(), "pig removed");
            h.assertValueEqual(1, count(player, NpcItems.SOULSTONE_EMPTY.get()), "one empty stone left");
            h.assertValueEqual(1, count(player, NpcItems.SOULSTONE_FILLED.get()), "one filled stone");
            var data = firstOf(player, NpcItems.SOULSTONE_FILLED.get()).get(NpcComponents.SOULSTONE.get());
            h.assertTrue(data != null, "stone has data");
            h.assertValueEqual("entity.minecraft.pig", data.name(), "type key");
            h.assertValueEqual("minecraft:pig", data.entity().getStringOr("id", ""), "entity id");
            h.assertFalse(data.entity().contains("UUID"), "no identity stored");
            h.assertFalse(data.entity().contains("Passengers"), "no passengers stored");
            h.assertFalse(data.displayName().isPresent(), "unnamed pig has no display name");
            h.assertFalse(sent(messages, "availability.permission"), "no refusal");
        } finally {
            pig.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void storeRefusesPlayerAndNpc(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = stoneHolder(h, "GtSoulRefuseP", 2, messages);
        ServerPlayer other = h.makeMockServerPlayerInLevel();
        var npc = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(), new BlockPos(8, 1, 6));
        try {
            h.assertFalse(ItemSoulstoneEmpty.store(other, player.getMainHandItem(), player), "player refused");
            h.assertTrue(sent(messages, "availability.permission"), "permission message for the player");
            messages.clear();
            h.assertFalse(ItemSoulstoneEmpty.store(npc, player.getMainHandItem(), player), "npc refused");
            h.assertTrue(sent(messages, "availability.permission"), "permission message for the npc");
            h.assertFalse(npc.isRemoved(), "npc stays");
            h.assertFalse(other.isRemoved(), "player stays");
            h.assertValueEqual(2, count(player, NpcItems.SOULSTONE_EMPTY.get()), "stones unchanged");
            h.assertValueEqual(0, count(player, NpcItems.SOULSTONE_FILLED.get()), "nothing filled");
        } finally {
            npc.discard();
            NpcStoryGameTests.removePlayer(h, other);
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void storeRefusesSomeoneElsesPet(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer other = stoneHolder(h, "GtSoulPetOther", 3, messages);
        var masterMessages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer master = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtSoulPetMaster", masterMessages::add);
        master.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(NpcItems.SOULSTONE_EMPTY.get(), 1));
        var ownerMessages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer owner = stoneHolder(h, "GtSoulPetOwner", 2, ownerMessages);
        var wolf = h.spawn(net.minecraft.world.entity.EntityType.WOLF, new BlockPos(20, 1, 6));
        var cat = h.spawn(net.minecraft.world.entity.EntityType.CAT, new BlockPos(22, 1, 6));
        try {
            wolf.tame(owner);
            cat.tame(owner);
            for (ServerPlayer thief : new ServerPlayer[] {other, master}) {
                var m = thief == other ? messages : masterMessages;
                h.assertFalse(ItemSoulstoneEmpty.store(wolf, thief.getMainHandItem(), thief), "wolf refused for " + thief.getName().getString());
                h.assertTrue(sent(m, "availability.permission"), "permission message");
                m.clear();
                h.assertFalse(ItemSoulstoneEmpty.store(cat, thief.getMainHandItem(), thief), "cat refused for " + thief.getName().getString());
                h.assertFalse(wolf.isRemoved() || cat.isRemoved(), "the pets are still in the level");
                h.assertValueEqual(0, count(thief, NpcItems.SOULSTONE_FILLED.get()), "nothing filled");
            }
            h.assertValueEqual(3, count(other, NpcItems.SOULSTONE_EMPTY.get()), "stones unchanged");
            h.assertTrue(ItemSoulstoneEmpty.store(wolf, owner.getMainHandItem(), owner), "the owner stores the wolf");
            h.assertTrue(ItemSoulstoneEmpty.store(cat, owner.getMainHandItem(), owner), "the owner stores the cat");
            h.assertValueEqual(2, count(owner, NpcItems.SOULSTONE_FILLED.get()), "two stones");
        } finally {
            wolf.discard();
            cat.discard();
            NpcStoryGameTests.removePlayer(h, other);
            NpcStoryGameTests.removePlayer(h, master);
            NpcStoryGameTests.removePlayer(h, owner);
        }
        h.succeed();
    }

    private static void storeTwiceGivesOneStone(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = stoneHolder(h, "GtSoulTwiceP", 2, messages);
        var pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(10, 1, 6));
        try {
            ItemStack hand = player.getMainHandItem();
            h.assertTrue(ItemSoulstoneEmpty.store(pig, hand, player), "first store");
            h.assertFalse(ItemSoulstoneEmpty.store(pig, hand, player), "second store of the removed pig");
            h.assertValueEqual(1, count(player, NpcItems.SOULSTONE_FILLED.get()), "one filled stone");
            h.assertValueEqual(1, count(player, NpcItems.SOULSTONE_EMPTY.get()), "one empty stone used");
        } finally {
            pig.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void storeLeavesRiderOut(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = stoneHolder(h, "GtSoulRiderP", 1, messages);
        var pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(12, 1, 6));
        var chicken = h.spawn(net.minecraft.world.entity.EntityType.CHICKEN, new BlockPos(12, 1, 6));
        try {
            h.assertTrue(chicken.startRiding(pig, true, false), "chicken rides the pig");
            h.assertTrue(ItemSoulstoneEmpty.store(pig, player.getMainHandItem(), player), "stored");
            var data = firstOf(player, NpcItems.SOULSTONE_FILLED.get()).get(NpcComponents.SOULSTONE.get());
            h.assertFalse(data.entity().contains("Passengers"), "rider left out of the stone");
            h.assertFalse(chicken.isRemoved(), "the chicken is still in the level");
            h.assertFalse(chicken.isPassenger(), "the chicken got off");
        } finally {
            pig.discard();
            chicken.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void storeThroughInteractEvent(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = stoneHolder(h, "GtSoulEventP", 1, messages);
        var pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(14, 1, 6));
        try {
            var event = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(player,
                    net.minecraft.world.InteractionHand.MAIN_HAND, pig);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
            h.assertTrue(event.isCanceled(), "the click is claimed");
            h.assertTrue(pig.isRemoved(), "pig stored through the event");
            h.assertValueEqual(1, count(player, NpcItems.SOULSTONE_FILLED.get()), "filled stone");
            h.assertValueEqual(0, count(player, NpcItems.SOULSTONE_EMPTY.get()), "empty stone used");
        } finally {
            pig.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void creativeStoreKeepsEmptyStone(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(NpcItems.SOULSTONE_EMPTY.get(), 1));
        var pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(16, 1, 6));
        try {
            h.assertTrue(ItemSoulstoneEmpty.store(pig, player.getMainHandItem(), player), "stored");
            h.assertTrue(pig.isRemoved(), "pig removed");
            h.assertValueEqual(1, count(player, NpcItems.SOULSTONE_EMPTY.get()), "empty stone kept");
            h.assertValueEqual(1, count(player, NpcItems.SOULSTONE_FILLED.get()), "filled stone given");
        } finally {
            pig.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static ItemStack stoneOf(net.minecraft.world.entity.LivingEntity target, ServerPlayer player) {
        ItemSoulstoneEmpty.store(target, player.getMainHandItem(), player);
        return firstOf(player, NpcItems.SOULSTONE_FILLED.get());
    }

    private static void releaseSpawnsWithNewUuid(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(NpcItems.SOULSTONE_EMPTY.get(), 1));
        var pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(18, 1, 6));
        java.util.List<net.minecraft.world.entity.Entity> released = new java.util.ArrayList<>();
        try {
            pig.setHealth(2f);
            java.util.UUID original = pig.getUUID();
            ItemStack stone = stoneOf(pig, player);
            h.assertFalse(stone.isEmpty(), "got a stone");
            BlockPos at = h.absolutePos(new BlockPos(18, 1, 10));
            var a = ItemSoulstoneFilled.release(player, stone, h.getLevel(), at);
            var b = ItemSoulstoneFilled.release(player, stone, h.getLevel(), at.east());
            h.assertTrue(a != null && b != null, "both released");
            released.add(a);
            released.add(b);
            h.assertTrue(a instanceof net.minecraft.world.entity.animal.pig.Pig, "a pig");
            h.assertValueEqual(at.getY() + 1.2, a.getY(), "stands above the block");
            h.assertValueEqual(at.getX() + 0.5, a.getX(), "centred x");
            h.assertValueEqual(at.getZ() + 0.5, a.getZ(), "centred z");
            var living = (net.minecraft.world.entity.LivingEntity) a;
            h.assertValueEqual(living.getMaxHealth(), living.getHealth(), "full health");
            h.assertTrue(!a.getUUID().equals(original), "new uuid, not the stored pig's");
            h.assertTrue(!a.getUUID().equals(b.getUUID()), "two releases, two uuids");
            h.assertTrue(stone.is(NpcItems.SOULSTONE_FILLED.get()) && !stone.isEmpty(), "release alone keeps the stone");
        } finally {
            pig.discard();
            released.forEach(e -> { if (e != null) { e.discard(); } });
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void releaseNpcIsHomedOnTheSpot(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        var npc = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(), new BlockPos(20, 1, 6));
        npc.display.setName("GtSoulNpc");
        // Build the stone by hand: NPCs are refused by default (SoulStoneNPCs false).
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        npc.saveAsPassenger(out);
        var tag = out.buildResult();
        noppes.npcs.clone.CloneStore.cleanTags(tag);
        ItemStack stone = new ItemStack(NpcItems.SOULSTONE_FILLED.get());
        stone.set(NpcComponents.SOULSTONE.get(), new noppes.npcs.items.SoulstoneData(tag,
                net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version(),
                npc.getType().getDescriptionId(), java.util.Optional.of("GtSoulNpc"), java.util.Optional.empty()));
        npc.discard();
        net.minecraft.world.entity.Entity released = null;
        try {
            BlockPos at = h.absolutePos(new BlockPos(20, 1, 10));
            released = ItemSoulstoneFilled.release(player, stone, h.getLevel(), at);
            h.assertTrue(released instanceof noppes.npcs.entity.EntityCustomNpc, "an npc");
            var spawned = (noppes.npcs.entity.EntityCustomNpc) released;
            h.assertValueEqual("GtSoulNpc", spawned.display.getName(), "name kept");
            h.assertValueEqual(at.above(), spawned.ai.getStartPos(), "homed on the spot");
            h.assertValueEqual(h.getLevel().dimension().identifier().toString(), spawned.getHomeDimension(), "home dimension");
        } finally {
            if (released != null) {
                released.discard();
            }
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void releaseFailureKeepsStone(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtSoulFailP", messages::add);
        try {
            var entity = new net.minecraft.nbt.CompoundTag();
            entity.putString("id", "minecraft:not_an_entity");
            ItemStack stone = new ItemStack(NpcItems.SOULSTONE_FILLED.get());
            stone.set(NpcComponents.SOULSTONE.get(), new noppes.npcs.items.SoulstoneData(entity,
                    net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version(), "entity.x",
                    java.util.Optional.empty(), java.util.Optional.empty()));
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stone);
            var result = ItemSoulstoneFilled.release(player, stone, h.getLevel(), h.absolutePos(new BlockPos(22, 1, 10)));
            h.assertTrue(result == null, "nothing spawned");
            h.assertTrue(sent(messages, "error.failedToSpawn"), "failure message");
            h.assertValueEqual(1, count(player, NpcItems.SOULSTONE_FILLED.get()), "stone kept");
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void releaseUseConsumesStone(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = stoneHolder(h, "GtSoulUseP", 1, messages);
        var pig = h.spawn(net.minecraft.world.entity.EntityType.PIG, new BlockPos(24, 1, 6));
        net.minecraft.world.entity.Entity released = null;
        try {
            h.assertTrue(ItemSoulstoneEmpty.store(pig, player.getMainHandItem(), player), "stored");
            ItemStack stone = firstOf(player, NpcItems.SOULSTONE_FILLED.get()).copy();
            player.getInventory().clearContent();
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stone);
            BlockPos at = h.absolutePos(new BlockPos(24, 1, 10));
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at),
                    net.minecraft.core.Direction.UP, at, false);
            var result = stone.useOn(new net.minecraft.world.item.context.UseOnContext(player,
                    net.minecraft.world.InteractionHand.MAIN_HAND, hit));
            h.assertTrue(result.consumesAction(), "used: " + result);
            h.assertValueEqual(0, count(player, NpcItems.SOULSTONE_FILLED.get()), "stone used up after the spawn");
            released = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.animal.pig.Pig.class,
                    new AABB(at).inflate(2)).stream().findFirst().orElse(null);
            h.assertTrue(released != null, "pig released at the block");
        } finally {
            pig.discard();
            if (released != null) {
                released.discard();
            }
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    // ---- pather and tool clicks on NPCs ----

    private static ItemStack patherIn(ServerPlayer player) {
        ItemStack stack = new ItemStack(NpcItems.MOVING_PATH.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    private static net.minecraft.world.InteractionResult clickBlock(ServerPlayer player, ItemStack stack, BlockPos at) {
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at),
                net.minecraft.core.Direction.UP, at, false);
        return stack.useOn(new net.minecraft.world.item.context.UseOnContext(player,
                net.minecraft.world.InteractionHand.MAIN_HAND, hit));
    }

    private static long messageCount(java.util.List<net.minecraft.network.chat.Component> messages, String key) {
        return messages.stream().filter(c -> c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals(key)).count();
    }

    private static noppes.npcs.entity.EntityCustomNpc patherNpc(GameTestHelper h, BlockPos at, String name) {
        var npc = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(), at);
        npc.display.setName(name);
        return npc;
    }

    private static void patherRegistersNpcOnce(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtPatherRegP", messages::add);
        var npc = patherNpc(h, new BlockPos(4, 1, 4), "GtPatherRegNpc");
        try {
            ItemStack stack = patherIn(player);
            npc.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
            var target = stack.get(NpcComponents.PATHER_TARGET.get());
            h.assertTrue(target != null, "target stored");
            h.assertValueEqual(npc.getUUID(), target.npc(), "npc uuid");
            h.assertValueEqual(h.getLevel().dimension(), target.level(), "level");
            h.assertValueEqual(1L, messageCount(messages, "message.pather.register"), "one register message");
            npc.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertValueEqual(1L, messageCount(messages, "message.pather.register"), "no second message");
        } finally {
            npc.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void patherSetsHome(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtPatherHomeP", messages::add);
        var npc = patherNpc(h, new BlockPos(6, 1, 4), "GtPatherHomeNpc");
        try {
            ItemStack stack = patherIn(player);
            npc.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertValueEqual(0, npc.ai.getMovingType(), "precondition: not a path walker");
            BlockPos at = h.absolutePos(new BlockPos(8, 1, 8));
            h.assertTrue(clickBlock(player, stack, at).consumesAction(), "click used");
            h.assertValueEqual(at, npc.ai.getStartPos(), "home set to the block");
            h.assertValueEqual(1L, messageCount(messages, "message.pather.home"), "home message");
        } finally {
            npc.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void patherAppendsPoints(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtPatherAddP", messages::add);
        var npc = patherNpc(h, new BlockPos(8, 1, 4), "GtPatherAddNpc");
        try {
            npc.ai.setMovingType(2);
            npc.ai.setMovingPath(java.util.List.of()); // a spawned NPC's path holds its start position
            h.assertValueEqual(0, npc.ai.getMovingPathSize(), "precondition: empty path");
            ItemStack stack = patherIn(player);
            npc.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
            BlockPos first = h.absolutePos(new BlockPos(10, 1, 10));
            clickBlock(player, stack, first);
            h.assertValueEqual(1, npc.ai.getMovingPathSize(), "first point added");
            h.assertValueEqual(1L, messageCount(messages, "message.pather.added"), "added message");
            h.assertValueEqual(0L, messageCount(messages, "message.pather.warn.added"), "no warning for the first point");
            clickBlock(player, stack, first);
            h.assertValueEqual(1, npc.ai.getMovingPathSize(), "same block is not added again");
            BlockPos second = first.offset(2, 0, 0);
            clickBlock(player, stack, second);
            h.assertValueEqual(2, npc.ai.getMovingPathSize(), "second point added");
            clickBlock(player, stack, second);
            h.assertValueEqual(2, npc.ai.getMovingPathSize(), "the last point is compared, not the first");
            h.assertValueEqual(0L, messageCount(messages, "message.pather.warn.added"), "near point: no warning");
            BlockPos far = second.offset(40, 0, 0);
            clickBlock(player, stack, far);
            h.assertValueEqual(3, npc.ai.getMovingPathSize(), "far point added");
            h.assertValueEqual(1L, messageCount(messages, "message.pather.warn.added"), "far point warns");
            h.assertValueEqual(far.getX(), npc.ai.getMovingPath().get(2)[0], "far point stored");
        } finally {
            npc.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void patherWithMissingNpc(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtPatherGoneP", messages::add);
        var npc = patherNpc(h, new BlockPos(10, 1, 4), "GtPatherGoneNpc");
        try {
            ItemStack stack = patherIn(player);
            npc.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
            var home = npc.ai.getStartPos();
            npc.discard();
            messages.clear();
            clickBlock(player, stack, h.absolutePos(new BlockPos(14, 1, 14)));
            h.assertTrue(messages.isEmpty(), "nothing sent: " + messages);
            h.assertValueEqual(home, npc.ai.getStartPos(), "nothing changed");
            h.assertTrue(noppes.npcs.items.ItemNpcMovingPath.target(stack, h.getLevel().getServer()) == null, "no npc found");
        } finally {
            npc.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void patherNeedsGamemaster(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtPatherPermP", messages::add);
        var npc = patherNpc(h, new BlockPos(12, 1, 4), "GtPatherPermNpc");
        try {
            ItemStack stack = patherIn(player);
            noppes.npcs.items.ItemNpcMovingPath.register(npc, stack, player);
            var home = npc.ai.getStartPos();
            messages.clear();
            var result = clickBlock(player, stack, h.absolutePos(new BlockPos(14, 1, 12)));
            h.assertValueEqual(net.minecraft.world.InteractionResult.FAIL, result, "refused");
            h.assertTrue(sent(messages, "availability.permission"), "permission message");
            h.assertValueEqual(home, npc.ai.getStartPos(), "nothing changed");
        } finally {
            npc.discard();
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void toolsClaimNpcClick(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtToolClaimP", messages::add);
        var control = patherNpc(h, new BlockPos(14, 1, 4), "GtToolClaimControl");
        var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(14, 1, 10));
        var npcs = new java.util.ArrayList<noppes.npcs.entity.EntityCustomNpc>();
        try {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            control.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(control.interactingEntities.contains(player), "control: an empty hand makes the npc interact");

            Item[] tools = {NpcItems.NPC_WAND.get(), NpcItems.MOB_CLONER.get(), NpcItems.MOUNTER.get(), NpcItems.SCRIPTER.get()};
            for (Item tool : tools) {
                var npc = patherNpc(h, new BlockPos(16, 1, 4), "GtToolClaimNpc");
                npcs.add(npc);
                npc.setTarget(zombie);
                h.assertTrue(npc.getTarget() == zombie, "precondition: targeting the zombie");
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(tool));
                var result = npc.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
                h.assertTrue(result.consumesAction(), tool + " claims the click: " + result);
                h.assertTrue(npc.getTarget() == null, tool + " cleared the target");
                h.assertTrue(npc.interactingEntities.isEmpty(), tool + " left the npc not interacting");
            }
        } finally {
            control.discard();
            zombie.discard();
            npcs.forEach(net.minecraft.world.entity.Entity::discard);
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void toolClickDropsTargetOnlyForGamemaster(GameTestHelper h) {
        ServerPlayer plain = NpcCommandGameTests.survivalServerPlayer(h, "GtToolDropPlain");
        ServerPlayer master = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtToolDropMaster", m -> {});
        var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(14, 1, 10));
        var npc = patherNpc(h, new BlockPos(16, 1, 4), "GtToolDropNpc");
        try {
            plain.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(NpcItems.MOB_CLONER.get()));
            master.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(NpcItems.MOB_CLONER.get()));
            npc.setTarget(zombie);
            var result = npc.interact(plain, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(result.consumesAction(), "the click is still claimed: " + result);
            h.assertTrue(npc.getTarget() == zombie, "a non-op's click leaves the target");
            result = npc.interact(master, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(result.consumesAction(), "claimed for the op: " + result);
            h.assertTrue(npc.getTarget() == null, "an op's click clears the target");
        } finally {
            npc.discard();
            zombie.discard();
            NpcStoryGameTests.removePlayer(h, plain);
            NpcStoryGameTests.removePlayer(h, master);
        }
        h.succeed();
    }

    // ---- mob cloner and teleporter ----

    private static net.minecraft.nbt.CompoundTag npcData(GameTestHelper h, String name) {
        var npc = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(), new BlockPos(2, 1, 2));
        npc.display.setName(name);
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        npc.saveWithoutId(out);
        npc.discard();
        var data = out.buildResult();
        data.putString("id", "customnpcs:customnpc");
        noppes.npcs.clone.CloneStore.cleanTags(data);
        return data;
    }

    private static ItemStack clonerIn(ServerPlayer player, noppes.npcs.items.ClonerSettings settings) {
        ItemStack stack = new ItemStack(NpcItems.MOB_CLONER.get());
        stack.set(NpcComponents.CLONER_SETTINGS.get(), settings);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
        return stack;
    }

    private static java.util.List<noppes.npcs.entity.EntityCustomNpc> npcsNamed(GameTestHelper h, String name) {
        return h.getLevel().getEntitiesOfClass(noppes.npcs.entity.EntityCustomNpc.class,
                new AABB(h.absolutePos(new BlockPos(0, 0, 0))).inflate(40), n -> n.display.getName().equals(name));
    }

    private static void discardNamed(GameTestHelper h, String name) {
        npcsNamed(h, name).forEach(net.minecraft.world.entity.Entity::discard);
    }

    private static void clonerSummonsServerClone(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtClonerAP", messages::add);
        var store = noppes.npcs.clone.CloneStore.of(h.getLevel().getServer());
        try {
            store.write(1, "GtClonerA", npcData(h, "GtClonerA"));
            ItemStack stack = clonerIn(player, new noppes.npcs.items.ClonerSettings("GtClonerA", 1, true,
                    java.util.Optional.empty(), 0));
            player.setShiftKeyDown(true);
            BlockPos block = h.absolutePos(new BlockPos(6, 0, 6));
            h.assertTrue(clickBlock(player, stack, block).consumesAction(), "click used");
            var found = npcsNamed(h, "GtClonerA");
            h.assertValueEqual(1, found.size(), "one npc summoned");
            h.assertValueEqual(block.above(), found.get(0).blockPosition(), "standing on the block");
            h.assertValueEqual(block.above(), found.get(0).ai.getStartPos(), "start position there");
            h.assertTrue(stack.get(NpcComponents.CLONER_SETTINGS.get()) != null, "settings kept");
        } catch (java.io.IOException | noppes.npcs.clone.CloneStore.InvalidNameException e) {
            throw new IllegalStateException(e);
        } finally {
            store.delete(1, "GtClonerA");
            discardNamed(h, "GtClonerA");
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void clonerSummonsEmbeddedNbt(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtClonerBP", messages::add);
        try {
            var data = npcData(h, "GtClonerB");
            int version = net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version();
            ItemStack stack = clonerIn(player, new noppes.npcs.items.ClonerSettings("", 0, false,
                    java.util.Optional.of(data), version));
            player.setShiftKeyDown(true);
            BlockPos block = h.absolutePos(new BlockPos(8, 0, 6));
            clickBlock(player, stack, block);
            var found = npcsNamed(h, "GtClonerB");
            h.assertValueEqual(1, found.size(), "one npc summoned");
            h.assertValueEqual(block.above(), found.get(0).blockPosition(), "standing on the block");
            var settings = stack.get(NpcComponents.CLONER_SETTINGS.get());
            h.assertValueEqual("GtClonerB", settings.name(), "empty name filled from the entity");
            h.assertTrue(settings.entityNbt().isPresent(), "embedded nbt kept");
        } finally {
            discardNamed(h, "GtClonerB");
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void clonerMissingCloneKeepsSettings(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtClonerCP", messages::add);
        try {
            var settings = new noppes.npcs.items.ClonerSettings("GtClonerMissing", 3, true, java.util.Optional.empty(), 0);
            ItemStack stack = clonerIn(player, settings);
            player.setShiftKeyDown(true);
            clickBlock(player, stack, h.absolutePos(new BlockPos(10, 0, 6)));
            h.assertTrue(messages.stream().anyMatch(c -> c.getString().equals("Failed to create an entity out of your clone")),
                    "failure message: " + messages);
            h.assertValueEqual(settings, stack.get(NpcComponents.CLONER_SETTINGS.get()), "settings unchanged");
            h.assertTrue(npcsNamed(h, "GtClonerMissing").isEmpty(), "nothing spawned");
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void clonerLegacyEmbeddedSpawns(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtClonerEP", messages::add);
        try {
            net.minecraft.nbt.CompoundTag legacy = legacyNpcEntity();
            legacy.putString("Name", "GtClonerLegacy");
            var settings = new noppes.npcs.items.ClonerSettings("GtClonerLegacy", 0, false,
                    java.util.Optional.of(legacy), 1343);
            ItemStack stack = clonerIn(player, settings);
            player.setShiftKeyDown(true);
            clickBlock(player, stack, h.absolutePos(new BlockPos(12, 0, 6)));
            var spawned = npcsNamed(h, "GtClonerLegacy");
            h.assertValueEqual(1, spawned.size(), "the 1.12.2 payload is upgraded and spawned: " + messages);
            h.assertValueEqual(Items.IRON_SWORD, spawned.get(0).getItemBySlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND)
                    .getItem(), "its held item is upgraded");
            h.assertValueEqual(settings, stack.get(NpcComponents.CLONER_SETTINGS.get()), "settings unchanged");
            discardNamed(h, "GtClonerLegacy");
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void clonerWithoutSneakDoesNothing(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtClonerDP", messages::add);
        var store = noppes.npcs.clone.CloneStore.of(h.getLevel().getServer());
        try {
            store.write(1, "GtClonerD", npcData(h, "GtClonerD"));
            ItemStack stack = clonerIn(player, new noppes.npcs.items.ClonerSettings("GtClonerD", 1, true,
                    java.util.Optional.empty(), 0));
            clickBlock(player, stack, h.absolutePos(new BlockPos(14, 0, 6)));
            h.assertTrue(npcsNamed(h, "GtClonerD").isEmpty(), "nothing spawned");
            h.assertTrue(messages.isEmpty(), "nothing said: " + messages);
        } catch (java.io.IOException | noppes.npcs.clone.CloneStore.InvalidNameException e) {
            throw new IllegalStateException(e);
        } finally {
            store.delete(1, "GtClonerD");
            discardNamed(h, "GtClonerD");
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void clonerNeedsGamemaster(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtClonerFP", messages::add);
        var store = noppes.npcs.clone.CloneStore.of(h.getLevel().getServer());
        try {
            store.write(1, "GtClonerF", npcData(h, "GtClonerF"));
            ItemStack stack = clonerIn(player, new noppes.npcs.items.ClonerSettings("GtClonerF", 1, true,
                    java.util.Optional.empty(), 0));
            player.setShiftKeyDown(true);
            var result = clickBlock(player, stack, h.absolutePos(new BlockPos(16, 0, 6)));
            h.assertValueEqual(net.minecraft.world.InteractionResult.FAIL, result, "refused");
            h.assertTrue(sent(messages, "availability.permission"), "permission message");
            h.assertTrue(npcsNamed(h, "GtClonerF").isEmpty(), "nothing spawned");
        } catch (java.io.IOException | noppes.npcs.clone.CloneStore.InvalidNameException e) {
            throw new IllegalStateException(e);
        } finally {
            store.delete(1, "GtClonerF");
            discardNamed(h, "GtClonerF");
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void teleporterJumpsToLookedBlock(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtTeleJumpP", messages::add);
        BlockPos pillar = h.absolutePos(new BlockPos(26, 1, 10));
        try {
            for (int y = 1; y <= 3; y++) {
                h.getLevel().setBlockAndUpdate(h.absolutePos(new BlockPos(26, y, 10)), Blocks.STONE.defaultBlockState());
            }
            // 10 blocks west of the 3 high pillar, eyes inside its height, looking east (yaw -90)
            BlockPos from = h.absolutePos(new BlockPos(16, 1, 10));
            player.snapTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, -90f, 0f);
            h.assertTrue(noppes.npcs.items.ItemTeleporter.jump(player), "jumped");
            h.assertValueEqual(pillar.getX() + 0.5, player.getX(), "x at the block centre");
            h.assertValueEqual(pillar.getZ() + 0.5, player.getZ(), "z at the block centre");
            h.assertValueEqual((double) h.absolutePos(new BlockPos(26, 5, 10)).getY(), player.getY(),
                    "one above the air block over the pillar");
            // the eye inside another entity's box: nothing happens (1.12.2)
            player.snapTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, -90f, 0f);
            var zombie = h.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(16, 1, 10));
            zombie.setNoAi(true);
            zombie.snapTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, 0f, 0f);
            h.assertFalse(noppes.npcs.items.ItemTeleporter.jump(player), "eye inside an entity");
            h.assertValueEqual(from.getX() + 0.5, player.getX(), "not moved by the entity rule");
            zombie.discard();
            // nothing within 80 blocks: high in the sky, looking up
            player.snapTo(from.getX() + 0.5, 200.0, from.getZ() + 0.5, 0f, -90f);
            h.assertFalse(noppes.npcs.items.ItemTeleporter.jump(player), "nothing in sight");
            h.assertValueEqual(200.0, player.getY(), "not moved");
            h.assertValueEqual(from.getX() + 0.5, player.getX(), "not moved sideways");
        } finally {
            for (int y = 1; y <= 3; y++) {
                h.getLevel().setBlockAndUpdate(h.absolutePos(new BlockPos(26, y, 10)), Blocks.AIR.defaultBlockState());
            }
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void teleporterSwingNeedsGamemaster(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer master = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtTeleSwingMP", messages::add);
        var others = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer plain = NpcCommandGameTests.survivalServerPlayer(h, "GtTeleSwingPP", others::add);
        try {
            for (int y = 1; y <= 3; y++) {
                h.getLevel().setBlockAndUpdate(h.absolutePos(new BlockPos(26, y, 14)), Blocks.STONE.defaultBlockState());
            }
            BlockPos from = h.absolutePos(new BlockPos(16, 1, 14));
            for (ServerPlayer p : new ServerPlayer[] {master, plain}) {
                p.snapTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, -90f, 0f);
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(NpcItems.TELEPORTER.get()));
                p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
            h.assertValueEqual(h.absolutePos(new BlockPos(26, 1, 14)).getX() + 0.5, master.getX(), "gamemaster jumped");
            h.assertValueEqual(from.getX() + 0.5, plain.getX(), "plain player stayed");
            h.assertTrue(sent(others, "availability.permission"), "permission message");
        } finally {
            for (int y = 1; y <= 3; y++) {
                h.getLevel().setBlockAndUpdate(h.absolutePos(new BlockPos(26, y, 14)), Blocks.AIR.defaultBlockState());
            }
            NpcStoryGameTests.removePlayer(h, master);
            NpcStoryGameTests.removePlayer(h, plain);
        }
        h.succeed();
    }

    private static void teleporterDeniesBlockUse(GameTestHelper h) {
        ServerPlayer player = NpcCommandGameTests.gamemasterSurvivalPlayer(h, "GtTeleUseP", m -> {});
        try {
            var hit = new net.minecraft.world.phys.BlockHitResult(h.absoluteVec(new net.minecraft.world.phys.Vec3(16.5, 1, 16.5)),
                    net.minecraft.core.Direction.UP, h.absolutePos(new BlockPos(16, 0, 16)), false);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(NpcItems.TELEPORTER.get()));
            var event = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player,
                    net.minecraft.world.InteractionHand.MAIN_HAND, hit.getBlockPos(), hit);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
            h.assertValueEqual(net.minecraft.util.TriState.FALSE, event.getUseBlock(), "the block is not used");
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            var other = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player,
                    net.minecraft.world.InteractionHand.MAIN_HAND, hit.getBlockPos(), hit);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(other);
            h.assertValueEqual(net.minecraft.util.TriState.DEFAULT, other.getUseBlock(), "any other item leaves it alone");
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void teleporterNeverBreaksBlocks(GameTestHelper h) {
        ItemStack stack = new ItemStack(NpcItems.TELEPORTER.get());
        BlockPos pos = h.absolutePos(new BlockPos(4, 0, 4));
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        h.assertFalse(stack.canDestroyBlock(h.getLevel().getBlockState(pos), h.getLevel(), pos, player),
                "the teleporter refuses to break blocks");
        var result = stack.use(h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(result instanceof net.minecraft.world.InteractionResult.Success success
                && success.swingSource() == net.minecraft.world.InteractionResult.SwingSource.NONE,
                "right-click does not swing: " + result);
        h.succeed();
    }

    // ---- 1.12.2 item tags to components (Task 9)

    private static final String LEGACY_FIXTURE = "/data/customnpcs/gametest_fixture/items/";
    static final int STONE_PIG = 0;
    private static final int STONE_NPC = 1;
    private static final int CLONER = 2;
    private static final int PATHER = 3;
    private static final int MAILBOX = 4;
    private static final int BENCH = 5;
    private static final int STONE_BROKEN = 6;
    private static final int PATHER_NO_UUID = 7;

    private static net.minecraft.nbt.CompoundTag legacyFixture(String name) {
        try (java.io.InputStream in = NpcItemGameTests.class.getResourceAsStream(LEGACY_FIXTURE + name)) {
            if (in == null) {
                throw new IllegalStateException("missing fixture " + name);
            }
            return noppes.npcs.clone.CloneText.parse(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException | noppes.npcs.clone.CloneText.ParseException e) {
            throw new IllegalStateException("bad fixture " + name, e);
        }
    }

    /** The 1.12.2 NPC held by the fixture's NPC soulstone, as 1.12.2 wrote it. */
    private static net.minecraft.nbt.CompoundTag legacyNpcEntity() {
        return legacyFixture("legacy_stones.json").getListOrEmpty("Items").getCompoundOrEmpty(STONE_NPC)
                .getCompoundOrEmpty("tag").getCompoundOrEmpty("Entity");
    }

    /** Fixture item {@code index} after {@code LegacyItems.fixList} (as every import path runs it), as a stack. */
    static ItemStack legacyStack(GameTestHelper h, int index, java.util.List<String> notes) {
        net.minecraft.nbt.ListTag items = legacyFixture("legacy_stones.json").getListOrEmpty("Items");
        new noppes.npcs.util.LegacyItems(h.getLevel().registryAccess()).fixList(items, "gt", notes);
        h.assertValueEqual(8, items.size(), "no fixture item dropped");
        return ItemStack.CODEC.parse(h.getLevel().registryAccess().createSerializationContext(
                net.minecraft.nbt.NbtOps.INSTANCE), items.getCompoundOrEmpty(index)).getOrThrow();
    }

    private static void legacySoulstoneBecomesComponent(GameTestHelper h) {
        ItemStack stone = legacyStack(h, STONE_PIG, new java.util.ArrayList<>());
        h.assertTrue(stone.is(NpcItems.SOULSTONE_FILLED.get()), "a filled soulstone");
        var data = stone.get(NpcComponents.SOULSTONE.get());
        h.assertTrue(data != null, "has the soulstone component");
        h.assertValueEqual(1343, data.dataVersion(), "marked 1.12.2 data");
        h.assertValueEqual("entity.minecraft.pig", data.name(), "the 1.12.2 name key is the pig's description id");
        h.assertValueEqual(java.util.Optional.of("Porky"), data.displayName(), "display name");
        h.assertValueEqual(java.util.Optional.of("gui.health,:,10"), data.extraText(), "extra text");
        h.assertTrue(stone.get(DataComponents.CUSTOM_DATA) == null, "no custom_data left");
        var released = ItemSoulstoneFilled.release(null, stone, h.getLevel(), h.absolutePos(new BlockPos(18, 1, 10)));
        try {
            h.assertTrue(released instanceof net.minecraft.world.entity.animal.pig.Pig, "a pig is released");
            h.assertValueEqual("Porky", released.getCustomName() == null ? "" : released.getCustomName().getString(),
                    "1.12.2 plain-string CustomName upgraded");
            h.assertValueEqual(10f, ((net.minecraft.world.entity.LivingEntity) released).getHealth(), "health");
            h.assertTrue(((net.minecraft.world.entity.LivingEntity) released)
                    .getItemBySlot(net.minecraft.world.entity.EquipmentSlot.SADDLE).is(Items.SADDLE),
                    "the 1.12.2 Saddle flag became the saddle equipment");
        } finally {
            if (released != null) {
                released.discard();
            }
        }
        h.succeed();
    }

    private static void legacyStoneWithoutEntityIsNoted(GameTestHelper h) {
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("Name", "entity.Pig.name");
        tag.putString("Extra", "kept");
        var item = new net.minecraft.nbt.CompoundTag();
        item.putString("id", "customnpcs:npcsoulstonefilled");
        item.putByte("Count", (byte) 1);
        item.putShort("Damage", (short) 0);
        item.put("tag", tag);
        var items = new net.minecraft.nbt.ListTag();
        items.add(item);
        var notes = new java.util.ArrayList<String>();
        new noppes.npcs.util.LegacyItems(h.getLevel().registryAccess()).fixList(items, "gt", notes);
        h.assertValueEqual(1, items.size(), "the stack is kept");
        ItemStack stone = ItemStack.CODEC.parse(h.getLevel().registryAccess().createSerializationContext(
                net.minecraft.nbt.NbtOps.INSTANCE), items.getCompoundOrEmpty(0)).getOrThrow();
        h.assertTrue(stone.is(NpcItems.SOULSTONE_FILLED.get()), "still a filled soulstone");
        var custom = stone.get(DataComponents.CUSTOM_DATA);
        h.assertTrue(custom != null && custom.copyTag().getStringOr("Extra", "").equals("kept")
                && custom.copyTag().contains("Name"), "its keys stay in custom_data");
        h.assertValueEqual(1L, notes.stream().filter(n -> n.contains("entry 0:") && n.contains("soulstone")).count(),
                "noted once: " + notes);
        h.succeed();
    }

    private static void legacyNpcSoulstoneReleases(GameTestHelper h) {
        ItemStack stone = legacyStack(h, STONE_NPC, new java.util.ArrayList<>());
        h.assertTrue(stone.get(NpcComponents.SOULSTONE.get()) != null, "has the soulstone component");
        var released = ItemSoulstoneFilled.release(null, stone, h.getLevel(), h.absolutePos(new BlockPos(18, 1, 10)));
        try {
            h.assertTrue(released instanceof noppes.npcs.entity.EntityCustomNpc, "an NPC is released");
            var npc = (noppes.npcs.entity.EntityCustomNpc) released;
            h.assertValueEqual("Stone Keeper", npc.display.getName(), "its 1.12.2 name");
            var sword = npc.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND);
            h.assertValueEqual(Items.IRON_SWORD, sword.getItem(), "its upgraded held item");
            h.assertValueEqual(10, sword.getDamageValue(), "the sword's 1.12.2 Damage");
        } finally {
            if (released != null) {
                released.discard();
            }
        }
        h.succeed();
    }

    private static void legacyClonerAndPatherConvert(GameTestHelper h) {
        ItemStack cloner = legacyStack(h, CLONER, new java.util.ArrayList<>());
        var settings = cloner.get(NpcComponents.CLONER_SETTINGS.get());
        h.assertTrue(settings != null, "cloner_settings");
        h.assertValueEqual("GtLegacyCloneName", settings.name(), "name");
        h.assertValueEqual(3, settings.tab(), "tab");
        h.assertTrue(settings.serverClone(), "serverClone");
        h.assertTrue(settings.entityNbt().isEmpty(), "no embedded entity");
        h.assertTrue(cloner.get(DataComponents.CUSTOM_DATA) == null, "cloner custom_data moved");

        ItemStack pather = legacyStack(h, PATHER, new java.util.ArrayList<>());
        var target = pather.get(NpcComponents.PATHER_TARGET.get());
        h.assertTrue(target != null, "pather_target");
        h.assertValueEqual(new java.util.UUID(1234567890123456789L, -987654321987654321L), target.npc(), "uuid from Most/Least");
        h.assertValueEqual(net.minecraft.world.level.Level.NETHER, target.level(), "NPCDIM -1 is the nether");
        h.assertTrue(pather.get(DataComponents.CUSTOM_DATA) == null, "pather custom_data moved (NPCID dropped)");
        h.succeed();
    }

    private static void legacyMailboxTypeAndBenchKept(GameTestHelper h) {
        ItemStack mailbox = legacyStack(h, MAILBOX, new java.util.ArrayList<>());
        h.assertTrue(mailbox.is(NpcBlocks.MAILBOX_ITEM.get()), "a mailbox item");
        ItemStack bench = legacyStack(h, BENCH, new java.util.ArrayList<>());
        h.assertTrue(bench.is(NpcBlocks.CARPENTRY_BENCH_ITEM.get()) && bench.getCount() == 1, "the bench loads");

        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtLegacyMailboxP");
        BlockPos floor = new BlockPos(12, 1, 12);
        BlockPos pos = floor.above();
        try {
            h.setBlock(floor, Blocks.STONE.defaultBlockState());
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, mailbox);
            clickBlock(player, mailbox, h.absolutePos(floor));
            BlockState placed = h.getBlockState(pos);
            h.assertTrue(placed.is(NpcBlocks.MAILBOX.get()), "mailbox placed");
            h.assertValueEqual(2, placed.getValue(BlockMailbox.TYPE), "type 2 from Damage 2");
        } finally {
            h.setBlock(pos, Blocks.AIR.defaultBlockState());
            h.setBlock(floor, Blocks.AIR.defaultBlockState());
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static void unconvertibleTagKeepsStack(GameTestHelper h) {
        var notes = new java.util.ArrayList<String>();
        ItemStack stone = legacyStack(h, STONE_BROKEN, notes);
        h.assertTrue(stone.is(NpcItems.SOULSTONE_FILLED.get()), "still a filled soulstone");
        h.assertTrue(stone.get(NpcComponents.SOULSTONE.get()) == null, "no component");
        var custom = stone.get(DataComponents.CUSTOM_DATA);
        h.assertTrue(custom != null && custom.copyTag().getStringOr("Entity", "").equals("broken"),
                "the tag stays in custom_data");
        h.assertValueEqual(1L, notes.stream().filter(n -> n.contains("entry " + STONE_BROKEN + ":") && n.contains("soulstone")).count(),
                "this stone noted once: " + notes);
        h.succeed();
    }

    private static void patherWithoutUuidKeepsTag(GameTestHelper h) {
        var notes = new java.util.ArrayList<String>();
        ItemStack pather = legacyStack(h, PATHER_NO_UUID, notes);
        h.assertTrue(pather.is(NpcItems.MOVING_PATH.get()), "the pather survives");
        h.assertTrue(pather.get(NpcComponents.PATHER_TARGET.get()) == null, "no target");
        var custom = pather.get(DataComponents.CUSTOM_DATA);
        h.assertTrue(custom != null && custom.copyTag().getIntOr("NPCID", -1) == 9
                && custom.copyTag().contains("NPCDIM"), "the 1.12.2 keys stay in custom_data");
        h.assertValueEqual(1L, notes.stream().filter(n -> n.contains("entry " + PATHER_NO_UUID + ":") && n.contains("pather")).count(),
                "this pather noted once: " + notes);
        h.succeed();
    }

    private static void legacyItemsSurviveMailImport(GameTestHelper h) {
        Path root = NpcStoryGameTests.privateRoot(h, "legacy_items_survive_mail_import");
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtStoneMailer");
        try {
            Path file = root.resolve("playerdata").resolve(player.getUUID().toString()).resolve("Legacy.json");
            Files.createDirectories(file.getParent());
            try (java.io.InputStream in = NpcItemGameTests.class.getResourceAsStream(LEGACY_FIXTURE + "legacy_stone_mail.json")) {
                Files.write(file, in.readAllBytes());
            }
            h.assertTrue(noppes.npcs.quest.LegacyPlayerImport.importIfNew(player, root.resolve("playerdata")), "imported");
            var mail = player.getData(noppes.npcs.registry.NpcAttachments.MAIL_DATA).mails().stream()
                    .filter(m -> m.subject().equals("GtStoneLetter")).findFirst().orElse(null);
            h.assertTrue(mail != null, "the letter is imported");
            h.assertValueEqual(1, mail.items().size(), "its item kept");
            var held = mail.items().getCompoundOrEmpty(0);
            ItemStack stack = ItemStack.CODEC.parse(h.getLevel().registryAccess().createSerializationContext(
                    net.minecraft.nbt.NbtOps.INSTANCE), held).getOrThrow();
            var data = stack.get(NpcComponents.SOULSTONE.get());
            h.assertTrue(data != null, "the mailed stone has the soulstone component: " + held);
            h.assertValueEqual(1343, data.dataVersion(), "marked 1.12.2 data");
            h.assertTrue(stack.get(DataComponents.CUSTOM_DATA) == null, "no custom_data left");
            h.succeed();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
            NpcStoryGameTests.deleteTree(root);
        }
    }

    /** A stone written at a later data version holds current-format data: the 1.12.2 upgrade must not touch it. */
    private static void soulstoneNewerDataVersionIsCurrent(GameTestHelper h) {
        var npc = h.spawn(noppes.npcs.registry.NpcEntities.CUSTOM_NPC.get(), new BlockPos(2, 1, 2));
        npc.display.setName("GtNewerStone");
        var drop = new noppes.npcs.entity.data.DropSet();
        drop.item = new ItemStack(Items.OAK_LOG, 3);
        npc.inventory.drops.add(drop);
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
                net.minecraft.util.ProblemReporter.DISCARDING, h.getLevel().registryAccess());
        npc.saveWithoutId(out);
        npc.discard();
        var tag = out.buildResult();
        tag.putString("id", "customnpcs:customnpc");
        noppes.npcs.clone.CloneStore.cleanTags(tag);
        int later = net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version() + 5;
        ItemStack stone = new ItemStack(NpcItems.SOULSTONE_FILLED.get());
        stone.set(NpcComponents.SOULSTONE.get(), new noppes.npcs.items.SoulstoneData(tag, later,
                "entity.customnpcs.customnpc.name", java.util.Optional.empty(), java.util.Optional.empty()));
        var released = ItemSoulstoneFilled.release(null, stone, h.getLevel(), h.absolutePos(new BlockPos(18, 1, 10)));
        try {
            h.assertTrue(released instanceof noppes.npcs.entity.EntityCustomNpc, "a stone from a later data version is read as current");
            var drops = ((noppes.npcs.entity.EntityCustomNpc) released).inventory.drops;
            h.assertValueEqual(1, drops.size(), "its drop");
            h.assertValueEqual(3, drops.get(0).item.getCount(),
                    "its current-format data was not run through the 1.12.2 upgrade");
        } finally {
            if (released != null) {
                released.discard();
            }
        }
        h.succeed();
    }

    private static void legacyStoneWithUnreadableEntity(GameTestHelper h) {
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        ServerPlayer player = NpcCommandGameTests.survivalServerPlayer(h, "GtBrokenStoneP", messages::add);
        try {
            var broken = new net.minecraft.nbt.CompoundTag();
            broken.putString("id", "othermod:gadget");
            ItemStack stone = new ItemStack(NpcItems.SOULSTONE_FILLED.get());
            stone.set(NpcComponents.SOULSTONE.get(), new noppes.npcs.items.SoulstoneData(broken, 1343,
                    "entity.othermod.gadget", java.util.Optional.empty(), java.util.Optional.empty()));
            var released = ItemSoulstoneFilled.release(player, stone, h.getLevel(), h.absolutePos(new BlockPos(18, 1, 10)));
            h.assertTrue(released == null, "an unknown 1.12.2 entity releases nothing");
            h.assertValueEqual(1L, messageCount(messages, "error.failedToSpawn"), "the player is told");
            h.assertTrue(!stone.isEmpty() && stone.get(NpcComponents.SOULSTONE.get()) != null, "the stone is kept");
        } finally {
            NpcStoryGameTests.removePlayer(h, player);
        }
        h.succeed();
    }

    private static java.util.List<ItemStack> dropsAround(GameTestHelper h, BlockPos pos) {
        AABB box = new AABB(h.absolutePos(pos)).inflate(2);
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, box).stream().map(ItemEntity::getItem).toList();
    }
}
