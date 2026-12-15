package noppes.npcs.items;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import noppes.npcs.CustomNpcs;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.command.CmdClone;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import noppes.npcs.registry.NpcComponents;

/** The mob cloner (1.12.2 {@code npcmobcloner}): summons the clone stored in its {@code cloner_settings}. */
public class ItemNpcCloner extends Item {

    public ItemNpcCloner(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player user = ctx.getPlayer();
        if (ctx.getHand() != InteractionHand.MAIN_HAND || user == null || !user.isShiftKeyDown()) {
            return InteractionResult.PASS; // the clone picker (plain use) waits for stage 4
        }
        if (!(user instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }
        if (!NpcItemRules.isGamemaster(player)) {
            player.sendSystemMessage(Component.translatable("availability.permission").withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }
        summon(player, ctx.getItemInHand(), ctx.getClickedPos());
        return InteractionResult.SUCCESS_SERVER;
    }

    /**
     * Summons the clone in {@code stack}'s settings on top of {@code clicked} (1.12.2 cloner branch of
     * {@code SPacketToolMobSpawner}). Returns the entity, or null after telling {@code player} that nothing could be
     * created; the settings are then kept (1.12.2 deleted them). A success with no {@code Name} stores the entity's name.
     */
    @Nullable
    public static Entity summon(ServerPlayer player, ItemStack stack, BlockPos clicked) {
        ClonerSettings settings = stack.get(NpcComponents.CLONER_SETTINGS.get());
        ServerLevel level = player.level();
        CompoundTag data = settings == null ? null : entityData(settings, level);
        Entity entity = data == null ? null : CmdClone.spawnClone(level, data, clicked.above(), null);
        if (entity == null) {
            player.sendSystemMessage(Component.literal("Failed to create an entity out of your clone"));
            return null;
        }
        if (settings.name().isEmpty()) {
            stack.set(NpcComponents.CLONER_SETTINGS.get(), new ClonerSettings(entity.getName().getString(),
                    settings.tab(), settings.serverClone(), settings.entityNbt(), settings.dataVersion()));
        }
        return entity;
    }

    /** The current entity data the settings name, or null when there is none or it cannot be read. */
    @Nullable
    private static CompoundTag entityData(ClonerSettings settings, ServerLevel level) {
        CompoundTag data = settings.serverClone() ? serverCloneData(settings, level) : currentEmbeddedData(settings, level);
        if (data != null && CloneStore.entityKind(data) == CloneStore.EntityKind.NOT_NPC) {
            CustomNpcs.LOGGER.warn("Cloner entity \"{}\" is not a CustomNPCs NPC; not spawned", settings.name());
            return null;
        }
        return data;
    }

    /** The stored clone (a legacy clone file is upgraded by {@code CloneFile.entityData}), or null. */
    @Nullable
    private static CompoundTag serverCloneData(ClonerSettings settings, ServerLevel level) {
        CloneStore store = CloneStore.of(level.getServer());
        String name = store.resolve(settings.tab(), settings.name()).orElse(null);
        if (name == null) {
            return null;
        }
        try {
            return store.read(settings.tab(), name).entityData(level.registryAccess());
        } catch (CloneStore.ReadException | RuntimeException e) {
            CustomNpcs.LOGGER.warn("Cloner clone \"{}\" in tab {} could not be read", name, settings.tab(), e);
            return null;
        }
    }

    /**
     * The embedded {@code EntityNBT} as the current data version reads it, or null when there is none or it cannot be
     * upgraded. {@code dataVersion} 0 (the field absent: written by this port's own tools) and the current or a later
     * version are read as they are; an earlier one (1.12.2's 1343) is upgraded: an NPC through
     * {@code LegacyCloneUpgrader}, any other entity through the DataFixer {@code ENTITY} reference.
     */
    @Nullable
    private static CompoundTag currentEmbeddedData(ClonerSettings settings, ServerLevel level) {
        CompoundTag embedded = settings.entityNbt().orElse(null);
        int version = settings.dataVersion();
        if (embedded == null || version == 0 || LegacyEntityData.isCurrent(version)) {
            return embedded == null ? null : embedded.copy();
        }
        try {
            return LegacyEntityData.upgrade(embedded, version, settings.name(), level.registryAccess());
        } catch (RuntimeException e) {
            CustomNpcs.LOGGER.warn("Cloner \"{}\" holds entity data that cannot be upgraded", settings.name(), e);
            return null;
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.item.cloner"));
        ClonerSettings settings = stack.get(NpcComponents.CLONER_SETTINGS.get());
        if (settings == null) {
            tooltip.accept(Component.translatable("info.item.cloner.empty.0"));
            tooltip.accept(Component.translatable("info.item.cloner.empty.1"));
        } else {
            tooltip.accept(Component.translatable("info.item.cloner.set.0", settings.name()));
            tooltip.accept(Component.translatable("info.item.cloner.set.1"));
        }
    }
}
