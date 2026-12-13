package noppes.npcs.registry;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import noppes.npcs.blocks.BlockMailbox;
import noppes.npcs.items.ItemMounter;
import noppes.npcs.items.ItemNpcCloner;
import noppes.npcs.items.ItemNpcMovingPath;
import noppes.npcs.items.ItemNpcScripter;
import noppes.npcs.items.ItemNpcWand;
import noppes.npcs.items.ItemSoulstoneEmpty;
import noppes.npcs.items.ItemSoulstoneFilled;
import noppes.npcs.items.ItemTeleporter;

/** Items and the creative tab. Replaces the 1.12.2 CustomItems / CustomTabs. */
public final class NpcItems {

    public static final DeferredItem<ItemNpcWand> NPC_WAND =
            NpcRegistries.ITEMS.registerItem("npcwand", ItemNpcWand::new, () -> new Item.Properties().stacksTo(1));

    public static final DeferredItem<ItemNpcCloner> MOB_CLONER =
            NpcRegistries.ITEMS.registerItem("npcmobcloner", ItemNpcCloner::new, () -> new Item.Properties().stacksTo(1));
    public static final DeferredItem<ItemNpcScripter> SCRIPTER =
            NpcRegistries.ITEMS.registerItem("npcscripter", ItemNpcScripter::new, () -> new Item.Properties().stacksTo(1));
    public static final DeferredItem<ItemMounter> MOUNTER =
            NpcRegistries.ITEMS.registerItem("npcmounter", ItemMounter::new, () -> new Item.Properties().stacksTo(1));
    public static final DeferredItem<ItemTeleporter> TELEPORTER =
            NpcRegistries.ITEMS.registerItem("npcteleporter", ItemTeleporter::new, () -> new Item.Properties().stacksTo(1));
    public static final DeferredItem<ItemSoulstoneEmpty> SOULSTONE_EMPTY = NpcRegistries.ITEMS.registerItem(
            "npcsoulstoneempty", ItemSoulstoneEmpty::new, () -> new Item.Properties().stacksTo(64));
    public static final DeferredItem<ItemSoulstoneFilled> SOULSTONE_FILLED = NpcRegistries.ITEMS.registerItem(
            "npcsoulstonefilled", ItemSoulstoneFilled::new, () -> new Item.Properties().stacksTo(1));
    public static final DeferredItem<ItemNpcMovingPath> MOVING_PATH = NpcRegistries.ITEMS.registerItem(
            "npcmovingpath", ItemNpcMovingPath::new, () -> new Item.Properties().stacksTo(1));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB =
            NpcRegistries.CREATIVE_TABS.register("tools", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.customnpcs"))
                    .icon(() -> NPC_WAND.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(NPC_WAND.get());
                        output.accept(MOB_CLONER.get());
                        output.accept(MOUNTER.get());
                        output.accept(SCRIPTER.get());
                        output.accept(TELEPORTER.get());
                        output.accept(MOVING_PATH.get());
                        output.accept(SOULSTONE_EMPTY.get());
                        output.accept(NpcBlocks.WAYPOINT_ITEM.get());
                        output.accept(NpcBlocks.BORDER_ITEM.get());
                        output.accept(NpcBlocks.REDSTONE_ITEM.get());
                        for (int type = 0; type < 3; type++) {
                            ItemStack mailbox = new ItemStack(NpcBlocks.MAILBOX_ITEM.get());
                            mailbox.set(DataComponents.BLOCK_STATE,
                                    BlockItemStateProperties.EMPTY.with(BlockMailbox.TYPE, type));
                            output.accept(mailbox);
                        }
                        output.accept(NpcBlocks.CARPENTRY_BENCH_ITEM.get());
                    })
                    .build());

    private NpcItems() {}

    /** Forces class loading so the holders are added before the registers are attached to the bus. */
    public static void init() {}
}
