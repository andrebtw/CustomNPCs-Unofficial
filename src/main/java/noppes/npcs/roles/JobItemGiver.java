package noppes.npcs.roles;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.CustomNpcs;
import noppes.npcs.availability.Availability;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.registry.NpcAttachments;
import noppes.npcs.roles.data.PlayerItemGiverData;
import noppes.npcs.util.CostItems;
import noppes.npcs.util.NpcLines;
import noppes.npcs.world.GlobalData;

/**
 * The item giver (1.12.2 {@code JobItemGiver}). Every 10 ticks while not attacking, each player within 3 blocks who
 * was not within 10 blocks at the previous check, whom the NPC can see and who meets {@code igAvailability}, is
 * {@linkplain #offer offered} the items. The player's {@code item_giver_data} record, by {@code ItemGiverId}, holds the
 * cooldown: {@code igCooldownType} 0 a timer of {@code igCooldown} seconds of wall clock, 1 once, 2 daily (a later
 * {@code gameTime / 24000}). {@code igGivingMethod}: 0 one random stack, 1 all, 2 those the player lacks, 3 all if the
 * player owns none, 4 chained (the stack at the player's index, which then advances; fixed 1.12.2 bug: index 0 was
 * skipped). An id of 0 takes the next {@code customnpcs_global} id when the NPC first ticks on the server.
 *
 * <p>The items ({@code igJobInventory}, the 1.12.2 {@code NpcMiscInventory} form {@code {NpcMiscInv: [{Slot, item}],
 * NpcMiscInvSize: 9}}) are kept as written, so an item that does not decode survives a save; it is not given.
 */
public final class JobItemGiver extends JobInterface {

    private static final int SIZE = 9;
    private static final double OFFER_RANGE = 3.0;
    private static final double RECHECK_RANGE = 10.0;
    private static final int CHECK_EVERY = 10;
    private static final int TIMER = 0;
    private static final int ONCE = 1;
    private static final int DAILY = 2;
    private static final int RANDOM = 0;
    private static final int ALL = 1;
    private static final int REMAINING = 2;
    private static final int WHEN_NOT_OWNED_ANY = 3;
    private static final int CHAINED = 4;

    private int itemGiverId;
    private int cooldownType;
    private int givingMethod;
    private int cooldown = 10;
    private final List<String> lines = new ArrayList<>(List.of("Have these items {player}"));
    /** The item compound of each slot, as written (empty: no item). */
    private final CompoundTag[] items = new CompoundTag[SIZE];
    private Availability availability = Availability.load(new CompoundTag());

    /** The players offered at a previous check who have not left the 10-block range since (1.12.2 recentlyChecked). */
    private final Set<UUID> recentlyChecked = new HashSet<>();
    private List<ServerPlayer> toCheck = List.of();
    private int nextCheck;
    private boolean warnedUndecodable;

    public JobItemGiver(EntityCustomNpc npc) {
        super(npc);
        for (int i = 0; i < SIZE; i++) {
            items[i] = new CompoundTag();
        }
    }

    @Override
    public JobType type() {
        return JobType.ITEM_GIVER;
    }

    public int itemGiverId() {
        return itemGiverId;
    }

    @Override
    public void load(ValueInput in) {
        CompoundTag root = root(in);
        itemGiverId = root.getIntOr("ItemGiverId", 0);
        cooldownType = root.getIntOr("igCooldownType", 0);
        givingMethod = root.getIntOr("igGivingMethod", 0);
        cooldown = root.getIntOr("igCooldown", 0);
        lines.clear();
        for (Tag tag : root.getListOrEmpty("igLines")) {
            if (tag instanceof CompoundTag line) {
                lines.add(line.getStringOr("Line", ""));
            }
        }
        for (int i = 0; i < SIZE; i++) {
            items[i] = new CompoundTag();
        }
        // 1.12.2 NBTTags.getItemStackList: the slot is an int (or a byte); entries without one, or outside the 9 slots,
        // are skipped
        for (Tag tag : root.getCompoundOrEmpty("igJobInventory").getListOrEmpty("NpcMiscInv")) {
            if (tag instanceof CompoundTag entry && entry.get("Slot") instanceof NumericTag slotTag) {
                int slot = slotTag.intValue();
                if (slot >= 0 && slot < SIZE) {
                    CompoundTag item = entry.copy();
                    item.remove("Slot");
                    items[slot] = item;
                }
            }
        }
        availability = Availability.load(root.getCompoundOrEmpty("igAvailability"));
    }

    @Override
    public void save(ValueOutput out) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("igCooldownType", cooldownType);
        tag.putInt("igGivingMethod", givingMethod);
        tag.putInt("igCooldown", cooldown);
        tag.putInt("ItemGiverId", itemGiverId);
        ListTag lineList = new ListTag();
        for (String line : lines) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Line", line);
            lineList.add(entry);
        }
        tag.put("igLines", lineList);
        ListTag itemList = new ListTag();
        for (int i = 0; i < SIZE; i++) {
            if (!items[i].isEmpty()) {
                CompoundTag entry = items[i].copy();
                entry.putInt("Slot", i);
                itemList.add(entry);
            }
        }
        CompoundTag inventory = new CompoundTag();
        inventory.put("NpcMiscInv", itemList);
        inventory.putInt("NpcMiscInvSize", SIZE);
        tag.put("igJobInventory", inventory);
        tag.put("igAvailability", availability.save());
        out.store(ROOT, tag);
    }

    @Override
    public boolean aiShouldExecute() {
        assignId();
        if (npc.isAttacking() || npc.tickCount < nextCheck) {
            return false;
        }
        nextCheck = npc.tickCount + CHECK_EVERY;
        List<ServerPlayer> near = new ArrayList<>();
        for (ServerPlayer player : npc.level().getEntitiesOfClass(ServerPlayer.class,
                npc.getBoundingBox().inflate(OFFER_RANGE))) {
            if (!recentlyChecked.contains(player.getUUID())) {
                near.add(player);
            }
        }
        Set<UUID> inRange = new HashSet<>();
        for (ServerPlayer player : npc.level().getEntitiesOfClass(ServerPlayer.class,
                npc.getBoundingBox().inflate(RECHECK_RANGE))) {
            inRange.add(player.getUUID());
        }
        recentlyChecked.retainAll(inRange);
        near.forEach(player -> recentlyChecked.add(player.getUUID()));
        toCheck = near;
        return !near.isEmpty();
    }

    @Override
    public boolean aiContinueExecute() {
        return false;
    }

    @Override
    public void aiStartExecuting() {
        for (ServerPlayer player : toCheck) {
            if (!player.isRemoved() && npc.hasLineOfSight(player) && availability.isAvailable(player)) {
                offer(player);
            }
        }
        toCheck = List.of();
    }

    /**
     * Offers the items to {@code player}: checks the cooldown, chooses the stacks by the giving method and checks that
     * the player has a free main slot for each, then gives them, says one random line and records the gift. Nothing
     * is given, said or recorded when any check fails.
     *
     * @return true when the items were given
     */
    public boolean offer(ServerPlayer player) {
        assignId();
        PlayerItemGiverData data = player.getData(NpcAttachments.ITEM_GIVER_DATA);
        if (!canPlayerInteract(data)) {
            return false;
        }
        ItemStack[] stacks = stacks(player);
        List<ItemStack> toGive = new ArrayList<>();
        int chainedSlot = -1;
        switch (givingMethod) {
            case ALL -> addAll(stacks, toGive);
            case REMAINING -> {
                for (ItemStack stack : stacks) {
                    if (!stack.isEmpty() && !playerHasItem(player, stack.getItem())) {
                        toGive.add(stack);
                    }
                }
            }
            case RANDOM -> {
                List<ItemStack> all = new ArrayList<>();
                addAll(stacks, all);
                if (!all.isEmpty()) {
                    toGive.add(all.get(npc.getRandom().nextInt(all.size())));
                }
            }
            case WHEN_NOT_OWNED_ANY -> {
                for (ItemStack stack : stacks) {
                    if (!stack.isEmpty() && playerHasItem(player, stack.getItem())) {
                        return false;
                    }
                }
                addAll(stacks, toGive);
            }
            case CHAINED -> {
                // the slot at the player's index, starting at 0; an empty slot is passed over
                int index = Math.floorMod(data.index(itemGiverId), SIZE);
                for (int i = 0; i < SIZE && chainedSlot < 0; i++) {
                    int slot = (index + i) % SIZE;
                    if (!stacks[slot].isEmpty()) {
                        chainedSlot = slot;
                        toGive.add(stacks[slot]);
                    }
                }
            }
            default -> {
                return false;
            }
        }
        if (toGive.isEmpty() || CostItems.freeSlots(player.getInventory()) < toGive.size()) {
            return false;
        }
        for (ItemStack stack : toGive) {
            give(player, stack.copy());
        }
        if (!lines.isEmpty()) {
            NpcLines.say(npc, player, lines.get(npc.getRandom().nextInt(lines.size())), "");
        }
        data.setTime(itemGiverId, cooldownType == DAILY ? day() : System.currentTimeMillis());
        if (givingMethod == CHAINED) {
            data.setIndex(itemGiverId, (chainedSlot + 1) % SIZE);
        }
        return true;
    }

    /** 1.12.2 {@code canPlayerInteract}; a daily giver turns an imported time into the current day first. */
    private boolean canPlayerInteract(PlayerItemGiverData data) {
        if (cooldownType == DAILY && data.isImported(itemGiverId)) {
            data.setTime(itemGiverId, day());
        }
        OptionalLong time = data.time(itemGiverId);
        return switch (cooldownType) {
            case TIMER -> time.isEmpty() || time.getAsLong() + cooldown * 1000L < System.currentTimeMillis();
            case ONCE -> time.isEmpty();
            case DAILY -> time.isEmpty() || day() > time.getAsLong();
            default -> false;
        };
    }

    private long day() {
        return npc.level().getGameTime() / 24000L;
    }

    /** Takes the next {@code customnpcs_global} id when the id is 0 (1.12.2 did it at load). */
    private void assignId() {
        MinecraftServer server = npc.level().getServer();
        if (itemGiverId == 0 && server != null && !npc.level().isClientSide()) {
            itemGiverId = GlobalData.get(server).nextItemGiverId();
        }
    }

    /** The decoded stack of each slot (empty when there is none or it does not decode). */
    private ItemStack[] stacks(ServerPlayer player) {
        var ops = player.level().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        ItemStack[] stacks = new ItemStack[SIZE];
        for (int i = 0; i < SIZE; i++) {
            stacks[i] = ItemStack.EMPTY;
            if (items[i].isEmpty() || CostItems.isNoItem(items[i])) {
                continue;
            }
            var parsed = ItemStack.CODEC.parse(ops, items[i]).result();
            if (parsed.isPresent()) {
                stacks[i] = parsed.get();
            } else if (!warnedUndecodable) {
                warnedUndecodable = true;
                CustomNpcs.LOGGER.warn("Item giver {} ({}): the item in slot {} ({}) does not decode and is not given",
                        npc.display.getName(), itemGiverId, i, items[i].getStringOr("id", "?"));
            }
        }
        return stacks;
    }

    private static void addAll(ItemStack[] stacks, List<ItemStack> to) {
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                to.add(stack);
            }
        }
    }

    /** 1.12.2: the main inventory or the armour holds the item. */
    private static boolean playerHasItem(ServerPlayer player, Item item) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            if (inventory.getItem(i).is(item)) {
                return true;
            }
        }
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST,
                EquipmentSlot.HEAD}) {
            if (player.getItemBySlot(slot).is(item)) {
                return true;
            }
        }
        return false;
    }

    /** Into the inventory with the pickup sound at the NPC (1.12.2 {@code givePlayerItem}); the rest is dropped. */
    private void give(ServerPlayer player, ItemStack stack) {
        if (player.getInventory().add(stack)) {
            RandomSource r = npc.getRandom();
            npc.level().playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS,
                    0.2f, ((r.nextFloat() - r.nextFloat()) * 0.7f + 1.0f) * 2.0f);
        }
        if (!stack.isEmpty()) {
            player.drop(stack, false, false);
        }
    }
}
