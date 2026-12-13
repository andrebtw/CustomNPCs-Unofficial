package noppes.npcs.gametest;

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
        FUNCTIONS.register("tools_claim_npc_click", () -> NpcItemGameTests::toolsClaimNpcClick);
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

    private static java.util.List<ItemStack> dropsAround(GameTestHelper h, BlockPos pos) {
        AABB box = new AABB(h.absolutePos(pos)).inflate(2);
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, box).stream().map(ItemEntity::getItem).toList();
    }
}
