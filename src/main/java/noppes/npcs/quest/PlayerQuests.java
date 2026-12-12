package noppes.npcs.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueInput;
import noppes.npcs.CustomNpcs;
import noppes.npcs.money.PlayerMoney;
import noppes.npcs.constants.EnumQuestCompletion;
import noppes.npcs.constants.EnumQuestRepeat;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.dialog.DialogRegistry;
import noppes.npcs.dialog.PlayerDialogData;
import noppes.npcs.entity.combat.NpcLoot;
import noppes.npcs.entity.data.DropSet;
import noppes.npcs.faction.Faction;
import noppes.npcs.faction.FactionRegistry;
import noppes.npcs.faction.PlayerFactionPoints;
import noppes.npcs.quest.PlayerQuestData.ActiveQuest;
import noppes.npcs.registry.NpcAttachments;

/**
 * The server-side quest rules: start, objective progress, completion and turn-in (1.12.2
 * {@code PlayerQuestController}, {@code QuestInterface}, {@code QuestObjective}, {@code PlayerQuestData} and
 * {@code SPacketQuestCompletionCheck}). Server thread only. An active quest whose quest is not in the registry is
 * ignored, never removed.
 */
public final class PlayerQuests {

    public enum StartResult { STARTED, NOT_SET_UP, REFUSED }

    private static final long MC_DAY = 24000L;
    private static final long MC_WEEK = 168000L;
    private static final long RL_DAY = 86400000L;
    private static final long RL_WEEK = 604800000L;

    /** Players in a turn-in: a next quest started there is not checked at once, so a chain of instant quests ends. */
    private static final Set<UUID> TURNING_IN = new HashSet<>();

    private PlayerQuests() {}

    // ---- start ----

    /**
     * 1.12.2 {@code canQuestBeAccepted}: not active; once finished, only a repeatable quest whose timer has passed
     * (game ticks for the MC repeats, wall-clock millis for the RL repeats).
     */
    public static boolean canAccept(PlayerQuestData data, Quest q, long gameTime, long wallMillis) {
        if (data.active().containsKey(q.id)) {
            return false;
        }
        var finished = data.finishedAt(q.id);
        if (finished.isEmpty()) {
            return true;
        }
        long at = finished.getAsLong();
        return switch (q.repeat()) {
            case NONE -> false;
            case REPEATABLE -> true;
            case MCDAILY -> gameTime - at >= MC_DAY;
            case MCWEEKLY -> gameTime - at >= MC_WEEK;
            case RLDAILY -> wallMillis - at >= RL_DAY;
            case RLWEEKLY -> wallMillis - at >= RL_WEEK;
        };
    }

    /**
     * 1.12.2 {@code addActiveQuest}: a quest that is set up and acceptable (or {@code force}d) becomes active, the
     * player is told, and a quest with an item or dialog objective is checked at once (the items may already be
     * there, the dialog already read), unless it is the next quest of a turn-in (the poll in {@link QuestEvents}
     * checks it then).
     */
    public static StartResult start(ServerPlayer p, Quest q, boolean force) {
        MinecraftServer server = p.level().getServer();
        if (q == null || !q.isSetUp(DialogRegistry.get(server)::exists)) {
            return StartResult.NOT_SET_UP;
        }
        PlayerQuestData data = questData(p);
        if (!force && !canAccept(data, q, server.overworld().getGameTime(), System.currentTimeMillis())) {
            return StartResult.REFUSED;
        }
        ActiveQuest active = new ActiveQuest();
        active.startedAt = System.currentTimeMillis(); // 1.12.2 QuestData.startIn
        data.active().put(q.id, active);
        p.sendSystemMessage(Component.translatable("quest.newquest").append(":").append(Component.translatable(q.title())));
        if (!TURNING_IN.contains(p.getUUID()) && hasItemOrDialogObjective(q)) {
            checkCompletion(p, q.id);
        }
        return StartResult.STARTED;
    }

    /** Item and dialog progress can be there before the quest starts: such quests are checked on start and polled. */
    static boolean hasItemOrDialogObjective(Quest q) {
        return q.objectives().stream().anyMatch(o -> o.type == EnumQuestTask.ITEM || o.type == EnumQuestTask.DIALOG);
    }

    // ---- progress ----

    /** 1.12.2 {@code QuestObjective.getProgress}; an {@code ITEM} objective counts the matching inventory items. */
    public static int progress(ServerPlayer p, Quest q, QuestObjective o) {
        if (o.type == EnumQuestTask.ITEM) {
            return Math.min(countItems(p, o), o.maxProgress);
        }
        if (o.type == EnumQuestTask.DIALOG) {
            return dialogData(p).has(o.targetId) ? 1 : 0;
        }
        ActiveQuest active = questData(p).active().get(q.id);
        if (active == null) {
            return 0;
        }
        return switch (o.type) {
            case LOCATION -> active.found(o.index) ? 1 : 0;
            case CRAFT -> active.crafted(o.index);
            default -> active.count(o.index); // KILL, AREAKILL, MANUAL
        };
    }

    /**
     * 1.12.2 {@code QuestObjective.setProgress}: DIALOG and LOCATION take 0 or 1, the others 0 to the maximum, an
     * {@code ITEM} objective cannot be set; the progress messages are sent, then completion is checked. As in 1.12.2
     * the location, kill, manual and craft lines here ignore {@code ShowProgressInChat} (1.12.2 gated only its
     * dialog line, which is not sent here).
     *
     * @throws IllegalArgumentException for an ITEM objective, a value out of range, or a quest that is not active
     */
    public static void setProgress(ServerPlayer p, Quest q, QuestObjective o, int value) {
        if (o.type == EnumQuestTask.ITEM) {
            throw new IllegalArgumentException("Cannot set the progress of an item objective");
        }
        ActiveQuest active = questData(p).active().get(q.id);
        if (active == null) {
            throw new IllegalArgumentException("Quest " + q.id + " is not active");
        }
        switch (o.type) {
            case DIALOG -> {
                requireRange(value, 1);
                if (value == 1) {
                    dialogData(p).read(o.targetId);
                } else {
                    dialogData(p).remove(o.targetId);
                }
            }
            case LOCATION -> {
                requireRange(value, 1);
                if (active.found(o.index) == (value == 1)) {
                    return; // unchanged: 1.12.2 returned before the completion check
                }
                active.setFound(o.index, o.targetName, value == 1);
                if (value == 1) {
                    p.sendSystemMessage(Component.translatable("quest.message.location.1",
                            Component.translatable(o.targetName), q.title()));
                }
            }
            case CRAFT -> {
                requireRange(value, o.maxProgress);
                active.setCrafted(o.index, o.itemTag, value);
                Component item = itemName(p, o.itemTag);
                p.sendSystemMessage(value >= o.maxProgress
                        ? Component.translatable("quest.message.craft.1", item, q.title())
                        : Component.translatable("quest.message.craft.0", item, "" + value, "" + o.maxProgress, q.title()));
            }
            default -> { // KILL, AREAKILL, MANUAL
                requireRange(value, o.maxProgress);
                int current = active.count(o.index);
                if (current != value) {
                    String key = o.type == EnumQuestTask.MANUAL ? "manual" : "kill";
                    if (current < value) {
                        p.sendSystemMessage(Component.translatable("quest.message." + key + ".0",
                                Component.translatable(o.targetName), "" + value, "" + o.maxProgress, q.title()));
                    }
                    active.setCount(o.index, o.targetName, value);
                    if (value >= o.maxProgress) {
                        p.sendSystemMessage(Component.translatable("quest.message." + key + ".1",
                                Component.translatable(o.targetName), q.title()));
                    }
                }
            }
        }
        checkCompletion(p, q.id);
    }

    private static void requireRange(int value, int max) {
        if (value < 0 || value > max) {
            throw new IllegalArgumentException(max == 1 ? "Progress has to be 0 or 1"
                    : "Progress has to be between 0 and " + max);
        }
    }

    // ---- completion ----

    /**
     * 1.12.2 {@code QuestInterface.isCompleted} by {@code Step}: 0 and 1 need every objective (1 orders the
     * counting, see the progress events), 2 any one of them.
     */
    public static boolean isComplete(ServerPlayer p, Quest q) {
        ActiveQuest active = questData(p).active().get(q.id);
        if (active == null) {
            return false;
        }
        boolean complete = true;
        for (QuestObjective o : q.objectives()) {
            complete = progress(p, q, o) >= o.maxProgress;
            if (!complete && q.step() != 2) {
                return false;
            }
            if (complete && q.step() == 2) {
                return true;
            }
        }
        return complete;
    }

    /**
     * 1.12.2 {@code checkQuestCompletion}: once the objectives are done the quest is marked completed. An
     * {@code Instant} quest is turned in at once (ruling 4); an {@code Npc} quest tells the player it is completed
     * and waits for its turn-in. Does nothing for a quest that is not active or not in the registry.
     */
    public static void checkCompletion(ServerPlayer p, int questId) {
        ActiveQuest active = questData(p).active().get(questId);
        Quest q = active == null ? null : QuestRegistry.get(p.level().getServer()).get(questId);
        if (q == null || !isComplete(p, q)) {
            return;
        }
        if (active.completed && q.completion() == EnumQuestCompletion.Npc) {
            return;
        }
        active.completed = true;
        if (q.completion() == EnumQuestCompletion.Instant) {
            turnIn(p, q);
        } else {
            p.sendSystemMessage(Component.translatable("quest.completed").append(": ").append(Component.translatable(q.title())));
        }
    }

    // ---- turn-in ----

    /**
     * {@code SPacketQuestCompletionCheck} order: roll the rewards, take the {@code LeaveItem} objective items, XP,
     * faction points, reward items, the quest command, finish (forgetting), the next quest, the finished message.
     * Does nothing unless the quest is active and its objectives are done; waits while the player is dead (the quest
     * stays completed and the recheck in {@link QuestEvents} turns it in after the respawn).
     */
    public static void turnIn(ServerPlayer p, Quest q) {
        if (!questData(p).active().containsKey(q.id) || !isComplete(p, q) || p.isDeadOrDying()) {
            return;
        }
        if (!TURNING_IN.add(p.getUUID())) {
            return; // a quest command that turns in another quest: 1.12.2 needed a client round trip for that
        }
        try {
            giveRewardsAndFinish(p, q);
        } finally {
            TURNING_IN.remove(p.getUUID());
        }
    }

    private static void giveRewardsAndFinish(ServerPlayer p, Quest q) {
        MinecraftServer server = p.level().getServer();
        List<ItemStack> items = rewardItems(p, q);
        takeObjectiveItems(p, q);
        if (q.rewardExp() > 0) {
            RandomSource r = p.level().getRandom();
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.NEUTRAL,
                    0.1f, 0.5f * ((r.nextFloat() - r.nextFloat()) * 0.7f + 1.8f));
            p.giveExperiencePoints(q.rewardExp());
        }
        payMoney(p, q);
        logSkippedRewards(q);
        addFactionPoints(p, q);
        for (ItemStack stack : items) {
            givePlayerItem(p, stack);
        }
        if (!q.command().isEmpty()) {
            runCommand(p, q.command());
        }
        finish(p, q, true);
        Quest next = QuestRegistry.get(server).get(q.nextQuestId());
        if (next != null) {
            start(p, next, false);
        }
        p.sendSystemMessage(Component.translatable("quest.finished").append(":").append(Component.translatable(q.title())));
    }

    /**
     * 1.12.2 {@code NoppesUtilServer.runCommand}: refused (and logged) when command blocks do not work in the
     * player's level; {@code @dp} becomes the player's name and {@code @npc} {@code QuestCompletion}. Runs as the
     * server with gamemaster permission at the player's position and level, the player as its entity (ruling P4),
     * without command feedback.
     */
    private static void runCommand(ServerPlayer p, String command) {
        if (!p.level().isCommandBlockEnabled()) {
            CustomNpcs.LOGGER.warn("Cant run commands if CommandBlocks are disabled");
            return;
        }
        String resolved = command.replace("@dp", p.getScoreboardName()).replace("@npc", "QuestCompletion");
        MinecraftServer server = p.level().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack()
                .withPermission(LevelBasedPermissionSet.GAMEMASTER)
                .withLevel(p.level())
                .withPosition(p.position())
                .withEntity(p)
                .withSuppressedOutput(), resolved);
    }

    /** The rolled reward items by {@code RewardType}: ALL every drop, RANDOM_ONE one of them, ONE_SELECT none (ruling 5). */
    private static List<ItemStack> rewardItems(ServerPlayer p, Quest q) {
        double base = NpcLoot.baseChance(p.getAttributeValue(Attributes.LUCK), 1, 0.0d, 0);
        RandomSource random = p.getRandom();
        List<ItemStack> rolled = new ArrayList<>();
        for (CompoundTag tag : q.rewardTags()) {
            DropSet drop = new DropSet();
            drop.load(TagValueInput.create(ProblemReporter.DISCARDING, p.level().registryAccess(), tag));
            if (drop.item.isEmpty() || !NpcLoot.passes(drop.chance, base, random.nextDouble())) {
                continue;
            }
            ItemStack stack = drop.createLoot(random, 0);
            if (!stack.isEmpty()) {
                rolled.add(stack);
            }
        }
        return switch (q.rewardType()) {
            case ALL -> rolled;
            case RANDOM_ONE -> rolled.isEmpty() ? rolled : List.of(rolled.get(random.nextInt(rolled.size())));
            case ONE_SELECT -> List.of();
        };
    }

    /** 1.12.2 {@code QuestInterface.handleComplete}: an ITEM objective with {@code LeaveItem} takes its items. */
    private static void takeObjectiveItems(ServerPlayer p, Quest q) {
        Inventory inventory = p.getInventory();
        for (QuestObjective o : q.objectives()) {
            if (o.type != EnumQuestTask.ITEM || !o.leaveItem) {
                continue;
            }
            ItemStack want = itemStack(p, o.itemTag);
            if (want.isEmpty()) {
                continue;
            }
            int left = o.maxProgress;
            for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
                ItemStack stack = inventory.getItem(i);
                if (compareItems(want, stack, o.ignoreDamage, o.ignoreNbt)) {
                    int taken = Math.min(left, stack.getCount());
                    stack.shrink(taken);
                    left -= taken;
                }
            }
        }
        inventory.setChanged();
    }

    /** 1.12.2 {@code FactionOptions.addPoints}: a negative amount flips the direction; hidden factions are silent. */
    private static void addFactionPoints(ServerPlayer p, Quest q) {
        FactionRegistry factions = FactionRegistry.get(p.level().getServer());
        PlayerFactionPoints points = p.getData(NpcAttachments.FACTION_POINTS);
        for (Quest.FactionReward reward : q.questFactionPoints()) {
            if (reward.factionId() < 0 || reward.points() == 0) {
                continue;
            }
            Faction faction = factions.get(reward.factionId());
            if (faction == null) {
                continue;
            }
            int value = Math.abs(reward.points());
            boolean decrease = reward.decrease() != (reward.points() < 0);
            if (!faction.hideFaction) {
                p.sendSystemMessage(Component.translatable(decrease ? "faction.decreasepoints" : "faction.increasepoints",
                        Component.translatable(faction.name), value));
            }
            points.add(faction, decrease ? -value : value);
        }
    }

    /** Money, donat and mail rewards come with 2d-4 (ruling 5). */
    /** 1.12.2 order: coins, then donations, after the experience; a credit that leaves the balance range is refused. */
    private static void payMoney(ServerPlayer p, Quest q) {
        PlayerMoney money = PlayerMoney.of(p);
        if (q.rewardMoney() > 0 && !money.addCoins(q.rewardMoney())) {
            CustomNpcs.LOGGER.warn("Quest {}: coin reward {} refused for {}, the balance would pass {}", q.id,
                    q.rewardMoney(), p.getScoreboardName(), PlayerMoney.MAX);
        }
        if (q.rewardDonat() > 0 && !money.addDonat(q.rewardDonat())) {
            CustomNpcs.LOGGER.warn("Quest {}: donation reward {} refused for {}, the balance would pass {}", q.id,
                    q.rewardDonat(), p.getScoreboardName(), PlayerMoney.MAX);
        }
    }

    private static void logSkippedRewards(Quest q) {
        CompoundTag mail = q.save().getCompoundOrEmpty("QuestMail");
        boolean hasMail = !mail.getStringOr("Subject", "").isEmpty() && !mail.getStringOr("Sender", "").isEmpty()
                && !mail.getCompoundOrEmpty("Message").isEmpty();
        if (hasMail) {
            CustomNpcs.LOGGER.info("Quest {}: the mail reward is not given yet", q.id);
        }
    }

    /** Into the inventory with the pickup sound; what does not fit is dropped at the player. */
    private static void givePlayerItem(ServerPlayer p, ItemStack stack) {
        if (p.getInventory().add(stack)) {
            RandomSource r = p.getRandom();
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2f,
                    ((r.nextFloat() - r.nextFloat()) * 0.7f + 1.0f) * 2.0f);
        }
        if (!stack.isEmpty()) {
            p.drop(stack, false, false);
        }
    }

    // ---- finish, stop, remove ----

    /**
     * Ends an active quest: finished at the overworld game time, or the wall-clock millis for the RL repeats
     * (1.12.2 {@code PlayerQuestData.finish}). With {@code forget} (1.12.2 {@code setQuestFinished}) a repeatable
     * quest also forgets its dialog objectives, {@code ForgetDialogues} and {@code ForgetQuests}.
     */
    public static void finish(ServerPlayer p, Quest q, boolean forget) {
        PlayerQuestData data = questData(p);
        data.active().remove(q.id);
        boolean realTime = q.repeat() == EnumQuestRepeat.RLDAILY || q.repeat() == EnumQuestRepeat.RLWEEKLY;
        data.markFinished(q.id, realTime ? System.currentTimeMillis() : p.level().getServer().overworld().getGameTime());
        if (!forget || q.repeat() == EnumQuestRepeat.NONE) {
            return;
        }
        PlayerDialogData dialogs = dialogData(p);
        for (QuestObjective o : q.objectives()) {
            if (o.type == EnumQuestTask.DIALOG) {
                dialogs.remove(o.targetId);
            }
        }
        for (int id : q.forgetDialogues()) {
            dialogs.remove(id);
        }
        for (int id : q.forgetQuests()) {
            data.removeFinished(id);
        }
    }

    /** 1.12.2 {@code quest stop}: the quest is no longer active; false if it was not. */
    public static boolean stop(ServerPlayer p, int questId) {
        return questData(p).active().remove(questId) != null;
    }

    /** 1.12.2 {@code quest remove}: neither active nor finished; false if it was neither. */
    public static boolean remove(ServerPlayer p, int questId) {
        PlayerQuestData data = questData(p);
        boolean wasActive = data.active().remove(questId) != null;
        return data.removeFinished(questId) || wasActive;
    }

    // ---- items ----

    /**
     * Ruling 8: the same item with the same components, counts aside; {@code ignoreDamage} ignores only
     * {@code minecraft:damage}, {@code ignoreNbt} every component. Empty stacks never match.
     */
    public static boolean compareItems(ItemStack want, ItemStack have, boolean ignoreDamage, boolean ignoreNbt) {
        if (want.isEmpty() || have.isEmpty() || !ItemStack.isSameItem(want, have)) {
            return false;
        }
        if (ignoreNbt) {
            return true;
        }
        ItemStack a = want.copyWithCount(1);
        ItemStack b = have.copyWithCount(1);
        if (ignoreDamage) {
            a.remove(DataComponents.DAMAGE);
            b.remove(DataComponents.DAMAGE);
        }
        return ItemStack.isSameItemSameComponents(a, b);
    }

    private static int countItems(ServerPlayer p, QuestObjective o) {
        ItemStack want = itemStack(p, o.itemTag);
        Inventory inventory = p.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (compareItems(want, stack, o.ignoreDamage, o.ignoreNbt)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** The objective's item (already in the 1.21.11 form); empty when it has none or it does not decode. */
    static ItemStack itemStack(ServerPlayer p, CompoundTag itemTag) {
        if (itemTag.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return ItemStack.CODEC.parse(p.level().registryAccess().createSerializationContext(NbtOps.INSTANCE), itemTag)
                .result().orElse(ItemStack.EMPTY);
    }

    private static Component itemName(ServerPlayer p, CompoundTag itemTag) {
        ItemStack stack = itemStack(p, itemTag);
        return stack.isEmpty() ? Component.literal(itemTag.getStringOr("id", "?")) : stack.getHoverName();
    }

    private static PlayerQuestData questData(ServerPlayer p) {
        return p.getData(NpcAttachments.QUEST_DATA);
    }

    private static PlayerDialogData dialogData(ServerPlayer p) {
        return p.getData(NpcAttachments.DIALOG_DATA);
    }
}
