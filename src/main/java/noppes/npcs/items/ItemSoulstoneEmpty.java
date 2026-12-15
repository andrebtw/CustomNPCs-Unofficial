package noppes.npcs.items;

import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import noppes.npcs.clone.CloneStore;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcComponents;
import noppes.npcs.registry.NpcItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/** The empty soulstone (1.12.2 {@code npcsoulstoneempty}): seals a creature inside. */
public class ItemSoulstoneEmpty extends Item {

    public ItemSoulstoneEmpty(Properties properties) {
        super(properties);
    }

    /**
     * The main-hand click on a living entity with an empty stone ({@code PlayerInteractEvent.EntityInteract}):
     * stores it, and claims the click either way (1.12.2 {@code cnpcEntityInteract}).
     */
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getTarget() instanceof LivingEntity target)) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!stack.is(NpcItems.SOULSTONE_EMPTY.get())) {
            return;
        }
        // Both sides claim the click, so neither the target's own interaction nor the stone's use runs; only the
        // server stores.
        if (player instanceof ServerPlayer serverPlayer) {
            store(target, stack, serverPlayer);
            event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
        } else {
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
        event.setCanceled(true);
    }

    /**
     * Seals {@code target} into a filled stone given to {@code player} (dropped at them when the inventory is
     * full), uses one empty stone outside creative and removes the target. Players are never stored; animals and NPCs
     * follow {@link NpcItemRules}. A removed or dead target is never stored, so a second click cannot fill a second
     * stone. Returns whether the entity was stored; a refusal is told to the player.
     */
    public static boolean store(LivingEntity target, ItemStack stack, ServerPlayer player) {
        if (target.isRemoved() || !target.isAlive() || !stack.is(NpcItems.SOULSTONE_EMPTY.get())) {
            return false;
        }
        boolean npc = target instanceof EntityCustomNpc;
        if (target instanceof Player || !(npc ? NpcItemRules.SOULSTONE_NPCS
                : NpcItemRules.SOULSTONE_ANIMALS && target instanceof Animal)) {
            player.sendSystemMessage(Component.translatable("availability.permission"));
            return false;
        }
        if (target instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwnerReference() != null
                && !pet.getOwnerReference().getUUID().equals(player.getUUID()) && !(player.isCreative() && NpcItemRules.isGamemaster(player))) {
            // A tamed animal belongs to its owner (ruling R11; 1.12.2 let anyone take it).
            player.sendSystemMessage(Component.translatable("availability.permission"));
            return false;
        }
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, target.registryAccess());
        String id = target.getEncodeId();
        if (id == null) {
            return false;
        }
        out.putString("id", id);
        target.saveWithoutId(out);
        CompoundTag data = out.buildResult();
        data.remove("Passengers");
        data.remove("UUID");
        if (npc) {
            CloneStore.cleanTags(data);
        }
        Optional<String> displayName = npc ? Optional.of(((EntityCustomNpc) target).display.getName())
                : target.hasCustomName() ? Optional.of(target.getCustomName().getString()) : Optional.empty();
        ItemStack stone = new ItemStack(NpcItems.SOULSTONE_FILLED.get());
        stone.set(NpcComponents.SOULSTONE.get(), new SoulstoneData(data,
                SharedConstants.getCurrentVersion().dataVersion().version(), target.getType().getDescriptionId(),
                displayName, Optional.empty()));
        target.discard();
        if (!player.isCreative()) {
            stack.shrink(1);
        }
        player.getInventory().placeItemBackInInventory(stone);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
            Consumer<Component> tooltip, TooltipFlag flag) {
        tooltip.accept(Component.translatable("info.item.soulstone.0"));
    }
}
