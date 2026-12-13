package noppes.npcs.gametest;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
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

    private static java.util.List<ItemStack> dropsAround(GameTestHelper h, BlockPos pos) {
        AABB box = new AABB(h.absolutePos(pos)).inflate(2);
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, box).stream().map(ItemEntity::getItem).toList();
    }
}
