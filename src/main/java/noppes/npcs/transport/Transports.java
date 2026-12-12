package noppes.npcs.transport;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.registry.NpcAttachments;

/** Unlocking transport locations and travelling to them (1.12.2 {@code RoleTransporter.unlock/transport}). */
public final class Transports {

    public enum TravelResult { TRAVELLED, UNKNOWN, LOCKED, NO_LEVEL, NO_MONEY, NO_ITEMS, BLOCKED }

    private Transports() {}

    public static PlayerTransportData data(ServerPlayer player) {
        return player.getData(NpcAttachments.TRANSPORT_DATA);
    }

    /** True when the location was newly unlocked; false when it is unknown or already unlocked. */
    public static boolean unlock(ServerPlayer player, int locationId) {
        MinecraftServer server = player.level().getServer();
        if (TransportRegistry.get(server).location(locationId) == null) { return false; }
        return data(player).add(locationId);
    }

    /**
     * Checks, in order: the location exists, it is default or unlocked, its level is loaded, the player has the
     * coins, then the items. The player is teleported first and pays only when the teleport happened (BLOCKED when an event
     * cancelled it or the player was removed); nothing is taken unless every check passes; creative players pay nothing.
     */
    public static TravelResult travel(ServerPlayer player, int locationId) {
        MinecraftServer server = player.level().getServer();
        TransportLocation loc = TransportRegistry.get(server).location(locationId);
        if (loc == null) { return TravelResult.UNKNOWN; }
        if (!loc.isDefault() && !data(player).has(loc.id())) { return TravelResult.LOCKED; }
        Optional<ResourceKey<Level>> key = TransportLocation.level(loc.dimension());
        ServerLevel level = key.map(server::getLevel).orElse(null);
        if (level == null) { return TravelResult.NO_LEVEL; }

        boolean pays = !player.isCreative();
        PlayerMoney money = PlayerMoney.of(player);
        Map<Item, Integer> needed = pays ? neededItems(player, loc) : Map.of();
        if (pays) {
            if (loc.cost() > 0 && money.coins() < loc.cost()) {
                player.sendSystemMessage(Component.translatable("transporter.hover.not.money"));
                return TravelResult.NO_MONEY;
            }
            if (!hasItems(player, needed)) {
                player.sendSystemMessage(Component.translatable("transporter.hover.not.item"));
                return TravelResult.NO_ITEMS;
            }
        }

        BlockPosCentre at = new BlockPosCentre(loc);
        ServerPlayer moved = player.teleport(new TeleportTransition(level, new Vec3(at.x, at.y, at.z), Vec3.ZERO,
                loc.yaw(), loc.pitch(), TeleportTransition.DO_NOTHING));
        if (moved == null) { return TravelResult.BLOCKED; }
        if (pays) {
            if (loc.cost() > 0) { money.addCoins(-loc.cost()); }
            takeItems(player, needed);
        }
        player.sendSystemMessage(Component.translatable("transporter.go.way"));
        return TravelResult.TRAVELLED;
    }

    /** The player lands at the centre of the location's block. */
    private record BlockPosCentre(double x, double y, double z) {
        BlockPosCentre(TransportLocation loc) {
            this(loc.pos().getX() + 0.5, loc.pos().getY(), loc.pos().getZ() + 0.5);
        }
    }

    /** The cost items by item type (components ignored, ruling 6); entries that do not decode are skipped. */
    private static Map<Item, Integer> neededItems(ServerPlayer player, TransportLocation loc) {
        Map<Item, Integer> needed = new LinkedHashMap<>();
        var ops = player.level().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        List<CompoundTag> entries = new ArrayList<>();
        for (int i = 0; i < loc.costItems().size(); i++) { entries.add(loc.costItems().getCompoundOrEmpty(i)); }
        for (CompoundTag entry : entries) {
            ItemStack stack = ItemStack.CODEC.parse(ops, entry).result().orElse(ItemStack.EMPTY);
            if (!stack.isEmpty()) { needed.merge(stack.getItem(), stack.getCount(), Integer::sum); }
        }
        return needed;
    }

    private static boolean hasItems(ServerPlayer player, Map<Item, Integer> needed) {
        Inventory inventory = player.getInventory();
        for (Map.Entry<Item, Integer> want : needed.entrySet()) {
            long have = 0;
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (stack.is(want.getKey())) { have += stack.getCount(); }
            }
            if (have < want.getValue()) { return false; }
        }
        return true;
    }

    private static void takeItems(ServerPlayer player, Map<Item, Integer> needed) {
        Inventory inventory = player.getInventory();
        for (Map.Entry<Item, Integer> want : needed.entrySet()) {
            int left = want.getValue();
            for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
                ItemStack stack = inventory.getItem(i);
                if (stack.is(want.getKey())) {
                    int taken = Math.min(left, stack.getCount());
                    stack.shrink(taken);
                    left -= taken;
                }
            }
        }
        inventory.setChanged();
    }
}
