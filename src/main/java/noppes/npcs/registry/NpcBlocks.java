package noppes.npcs.registry;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import noppes.npcs.blocks.BlockBorder;
import noppes.npcs.blocks.BlockCarpentryBench;
import noppes.npcs.blocks.BlockMailbox;
import noppes.npcs.blocks.BlockNpcRedstone;
import noppes.npcs.blocks.BlockWaypoint;
import noppes.npcs.blocks.tiles.TileBorder;
import noppes.npcs.blocks.tiles.TileRedstoneBlock;
import noppes.npcs.blocks.tiles.TileWaypoint;

/** Blocks, their items and block entity types. Replaces the 1.12.2 CustomBlocks. Ids are the 1.12.2 ids. */
public final class NpcBlocks {

    public static final DeferredBlock<BlockWaypoint> WAYPOINT = NpcRegistries.BLOCKS.registerBlock("npcwaypoint",
            BlockWaypoint::new, () -> Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(5.0f, 10.0f).noOcclusion());
    /** Unbreakable ({@code -1}), blast resistance 3 600 000 (as bedrock: TNT does not remove it) and no loot table. */
    public static final DeferredBlock<BlockBorder> BORDER = NpcRegistries.BLOCKS.registerBlock("npcborder",
            BlockBorder::new, () -> Properties.of().mapColor(MapColor.STONE).sound(SoundType.STONE)
                    .strength(-1.0f, 3_600_000.0f).noOcclusion().noLootTable());
    public static final DeferredBlock<BlockNpcRedstone> REDSTONE = NpcRegistries.BLOCKS.registerBlock(
            "npcredstoneblock", BlockNpcRedstone::new, () -> Properties.of().mapColor(MapColor.STONE)
                    .strength(50.0f, 2000.0f).noOcclusion());
    public static final DeferredBlock<BlockMailbox> MAILBOX = NpcRegistries.BLOCKS.registerBlock("npcmailbox",
            BlockMailbox::new, () -> Properties.of().mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(5.0f, 10.0f).noOcclusion());
    public static final DeferredBlock<BlockCarpentryBench> CARPENTRY_BENCH = NpcRegistries.BLOCKS.registerBlock(
            "npccarpentybench", BlockCarpentryBench::new, () -> Properties.of().mapColor(MapColor.WOOD)
                    .sound(SoundType.WOOD).strength(5.0f, 10.0f).noOcclusion());

    public static final DeferredItem<BlockItem> WAYPOINT_ITEM = NpcRegistries.ITEMS.registerSimpleBlockItem(WAYPOINT);
    public static final DeferredItem<BlockItem> BORDER_ITEM = NpcRegistries.ITEMS.registerSimpleBlockItem(BORDER);
    public static final DeferredItem<BlockItem> REDSTONE_ITEM = NpcRegistries.ITEMS.registerSimpleBlockItem(REDSTONE);
    public static final DeferredItem<BlockItem> MAILBOX_ITEM = NpcRegistries.ITEMS.registerSimpleBlockItem(MAILBOX);
    public static final DeferredItem<BlockItem> CARPENTRY_BENCH_ITEM =
            NpcRegistries.ITEMS.registerSimpleBlockItem(CARPENTRY_BENCH);

    /** Block entity types: the classes are empty shells until the waypoint, border and redstone tasks fill them. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileWaypoint>> WAYPOINT_BE =
            NpcRegistries.BLOCK_ENTITY_TYPES.register("waypoint",
                    () -> new BlockEntityType<>(TileWaypoint::new, WAYPOINT.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileBorder>> BORDER_BE =
            NpcRegistries.BLOCK_ENTITY_TYPES.register("border",
                    () -> new BlockEntityType<>(TileBorder::new, BORDER.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TileRedstoneBlock>> REDSTONE_BE =
            NpcRegistries.BLOCK_ENTITY_TYPES.register("redstone",
                    () -> new BlockEntityType<>(TileRedstoneBlock::new, REDSTONE.get()));

    private NpcBlocks() {}

    /** Forces class loading so the holders are added before the registers are attached to the bus. */
    public static void init() {}
}
