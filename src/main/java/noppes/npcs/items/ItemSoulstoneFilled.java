package noppes.npcs.items;

import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.storage.TagValueInput;
import noppes.npcs.CustomNpcs;
import noppes.npcs.entity.EntityCustomNpc;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import noppes.npcs.registry.NpcComponents;

/** The filled soulstone (1.12.2 {@code npcsoulstonefilled}): holds the entity in its {@code soulstone} component. */
public class ItemSoulstoneFilled extends Item {

    public ItemSoulstoneFilled(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player)
                || !(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.FAIL;
        }
        ItemStack stack = context.getItemInHand();
        if (release(player, stack, level, context.getClickedPos()) == null) {
            return InteractionResult.FAIL;
        }
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * The stored entity's data for {@link #release}, as the current data version reads it, or null when this stone
     * cannot be read. A stone written at a data version before the current one (1.12.2 wrote 1343) is upgraded here
     * (an NPC through {@code LegacyCloneUpgrader}, any other entity through the DataFixer {@code ENTITY} reference);
     * one written at the current or a later version is read as it is.
     */
    @Nullable
    private static CompoundTag currentEntityData(SoulstoneData data, ServerLevel level) {
        if (LegacyEntityData.isCurrent(data.dataVersion())) {
            return data.entity().copy();
        }
        try {
            return LegacyEntityData.upgrade(data.entity(), data.dataVersion(), data.name(), level.registryAccess());
        } catch (RuntimeException e) {
            CustomNpcs.LOGGER.warn("Soulstone \"{}\" holds entity data that cannot be upgraded", data.name(), e);
            return null;
        }
    }

    /**
     * Spawns the stored entity standing on {@code pos} (centred, {@code y + 1.2}) at full health with a new UUID; an
     * NPC is homed on that spot. Returns null and tells {@code player} when it cannot be spawned. The stone is
     * untouched: the caller uses it up after a successful release.
     */
    @Nullable
    public static Entity release(@Nullable ServerPlayer player, ItemStack stack, ServerLevel level, BlockPos pos) {
        SoulstoneData data = stack.get(NpcComponents.SOULSTONE.get());
        CompoundTag tag = data == null ? null : currentEntityData(data, level);
        Entity entity = tag == null ? null : create(tag, level);
        if (entity != null) {
            entity.snapTo(pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, entity.getYRot(), entity.getXRot());
            if (entity instanceof LivingEntity living) {
                living.setHealth(living.getMaxHealth());
            }
            if (entity instanceof EntityCustomNpc npc) {
                npc.ai.setStartPos(pos.above());
                npc.setHomeDimension(level.dimension().identifier().toString());
            }
            if (level.addFreshEntity(entity)) {
                return entity;
            }
        }
        if (player != null) {
            player.sendSystemMessage(Component.translatable("error.failedToSpawn"));
        }
        return null;
    }

    /** The entity of {@code tag} with a new UUID, no motion and no riders, or null when it does not decode. */
    @Nullable
    private static Entity create(CompoundTag tag, ServerLevel level) {
        tag.remove("UUID");
        tag.remove("Motion");
        tag.remove("Passengers");
        return EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag), level,
                EntitySpawnReason.SPAWN_ITEM_USE).orElse(null);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        SoulstoneData data = stack.get(NpcComponents.SOULSTONE.get());
        if (data == null) {
            tooltip.accept(Component.literal("Error").withStyle(ChatFormatting.RED));
            return;
        }
        MutableComponent name = Component.translatable(data.name());
        if (data.displayName().isPresent()) {
            MutableComponent shown = Component.translatable(data.displayName().get()).withStyle(ChatFormatting.BLUE);
            if (flag.isAdvanced()) {
                shown.append(Component.literal(" (").withStyle(ChatFormatting.DARK_GRAY))
                        .append(name.withStyle(ChatFormatting.DARK_GRAY))
                        .append(Component.literal(")").withStyle(ChatFormatting.DARK_GRAY));
            }
            name = shown;
        }
        tooltip.accept(name.withStyle(style -> style.getColor() == null ? style.withColor(ChatFormatting.BLUE) : style));
        data.extraText().ifPresent(extra -> {
            MutableComponent text = Component.empty();
            for (String key : extra.split(",")) {
                text.append(Component.translatable(key));
            }
            tooltip.accept(text);
        });
    }
}
