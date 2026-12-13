package noppes.npcs.quest;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import noppes.npcs.constants.EnumQuestTask;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.quest.PlayerQuestData.ActiveQuest;
import noppes.npcs.registry.NpcAttachments;

/**
 * Quest progress from the world (ruling 6): kills (1.12.2 {@code ServerEventsHandler.doKillQuest}), crafts
 * ({@code ScriptPlayerEventHandler.doCraftQuest}) and an inventory poll for item and dialog objectives (in place of
 * the 1.12.2 pickup, toss and {@code /give} checks), with a check of every active quest every 200 ticks.
 * Registered on {@code NeoForge.EVENT_BUS} by {@code CustomNpcs}. With {@code Step} 1 an objective counts only once every earlier objective is done; with {@code Step} 2 a quest
 * that is already complete counts nothing. Progress lines go to chat only with {@code ShowProgressInChat}. A login
 * imports the player's 1.12.2 progress once ({@link LegacyPlayerImport}).
 */
public final class QuestEvents {

    /** Ticks between two inventory checks of a player (1.12.2 checked 150 ms after a pickup or toss). */
    static final int POLL_TICKS = 20;

    /** Ticks between two checks of every active quest (1.12.2 {@code ServerTickHandler}: every 200 ticks). */
    static final int RECHECK_TICKS = 200;

    private QuestEvents() {}

    // ---- login ----

    /** Ruling 9: a player's first login after this slice imports their 1.12.2 player file, if the world has one. */
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            LegacyPlayerImport.importIfNew(p, LegacyPlayerImport.root(p.level().getServer()));
        }
    }

    // ---- kills ----

    /** The killer is the player, or the player owning the NPC or tamed animal that killed (1.12.2 cnpcLivingDeath). */
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) {
            return;
        }
        Entity source = event.getSource().getEntity();
        if (source == null) {
            source = event.getSource().getDirectEntity();
        }
        ServerPlayer killer = null;
        if (source instanceof ServerPlayer player) {
            killer = player;
        } else if (source instanceof EntityCustomNpc npc && npc.getOwner() instanceof ServerPlayer owner) {
            killer = owner;
        } else if (source instanceof TamableAnimal tamed && tamed.getOwner() instanceof ServerPlayer owner) {
            killer = owner;
        }
        if (killer != null) {
            countKill(killer, victim);
        }
    }

    /**
     * Counts the kill for the killer's KILL and AREAKILL objectives. When one of the killer's AREAKILL objectives
     * matches, every other player within its range (the largest, when several match) counts the kill once as well,
     * for their KILL and AREAKILL objectives (1.12.2 {@code doKillQuest(pl, entity, false)}).
     */
    public static void countKill(ServerPlayer killer, LivingEntity victim) {
        int range = countKillFor(killer, victim);
        if (range <= 0 || !(killer.level() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer other : List.copyOf(level.players())) {
            if (other != killer && other.distanceTo(killer) < range) {
                countKillFor(other, victim);
            }
        }
    }

    /** Counts the kill for one player; returns the largest range of their matching AREAKILL objectives, 0 if none. */
    private static int countKillFor(ServerPlayer p, LivingEntity victim) {
        ResourceKey<Level> where = p.level().dimension();
        int[] areaRange = {0};
        countProgress(p, (q, active, o) -> {
            if (!killMatches(o, victim, where)) {
                return false;
            }
            if (o.type == EnumQuestTask.AREAKILL) {
                areaRange[0] = Math.max(areaRange[0], o.range);
            }
            int amount = active.count(o.index);
            if (amount >= o.maxProgress) {
                return false;
            }
            amount++;
            active.setCount(o.index, o.targetName, amount);
            if (q.showProgressInChat()) {
                p.sendSystemMessage(amount >= o.maxProgress
                        ? Component.translatable("quest.message.kill.1", victim.getName(), q.title())
                        : Component.translatable("quest.message.kill.0", victim.getName(), "" + amount,
                                "" + o.maxProgress, q.title()));
            }
            return true;
        });
        return areaRange[0];
    }

    /**
     * Ruling 7: a KILL or AREAKILL objective matches when its target name is the victim's entity type id or its path,
     * or the display name, ignoring case; with {@code TargetPart} a part of the display name; with
     * {@code TargetTitle} an NPC's title (a part of it with {@code TargetPart}). {@code Dimension} -1/0/1 needs the
     * nether/overworld/end, below -1 counts anywhere, any other id never.
     */
    public static boolean killMatches(QuestObjective o, LivingEntity victim, ResourceKey<Level> where) {
        if ((o.type != EnumQuestTask.KILL && o.type != EnumQuestTask.AREAKILL) || o.targetName.isEmpty()) {
            return false;
        }
        if (o.dimension >= -1) {
            ResourceKey<Level> wanted = switch (o.dimension) {
                case -1 -> Level.NETHER;
                case 0 -> Level.OVERWORLD;
                case 1 -> Level.END;
                default -> null;
            };
            if (!where.equals(wanted)) {
                return false;
            }
        }
        String target = o.targetName;
        Identifier type = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType());
        String name = victim.getName().getString();
        if (target.equalsIgnoreCase(type.toString()) || target.equalsIgnoreCase(type.getPath())
                || target.equalsIgnoreCase(name)) {
            return true;
        }
        if (o.targetPart && name.contains(target)) {
            return true;
        }
        if (o.targetTitle && victim instanceof EntityCustomNpc npc) {
            String title = npc.display.getTitle();
            return title.equals(target) || (o.targetPart && title.contains(target));
        }
        return false;
    }

    // ---- crafts ----

    /** 1.12.2 {@code doCraftQuest}: the crafted stack counts for each matching CRAFT objective, up to its maximum. */
    public static void onCraft(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.getCrafting().isEmpty()) {
            return;
        }
        ItemStack crafted = event.getCrafting();
        countProgress(p, (q, active, o) -> {
            if (o.type != EnumQuestTask.CRAFT
                    || !PlayerQuests.compareItems(PlayerQuests.itemStack(p, o.itemTag), crafted, o.ignoreDamage, o.ignoreNbt)) {
                return false;
            }
            int amount = active.crafted(o.index);
            if (amount >= o.maxProgress) {
                return false;
            }
            amount = Math.min(amount + crafted.getCount(), o.maxProgress);
            active.setCrafted(o.index, o.itemTag, amount);
            if (q.showProgressInChat()) {
                p.sendSystemMessage(amount >= o.maxProgress
                        ? Component.translatable("quest.message.craft.1", crafted.getHoverName(), q.title())
                        : Component.translatable("quest.message.craft.0", crafted.getHoverName(), "" + amount,
                                "" + o.maxProgress, q.title()));
            }
            return true;
        });
    }

    // ---- locations ----

    /**
     * A waypoint named {@code name} reached the player (1.12.2 {@code TileWaypoint.update}): every LOCATION objective
     * whose target name equals it (case-sensitive) and is not found yet is marked found, with the
     * {@code quest.message.location.1} line when the quest has {@code ShowProgressInChat}, under the step rules of
     * {@link #countProgress}; a quest whose progress changed is checked for completion.
     *
     * @return true if any objective was marked
     */
    public static boolean findLocation(ServerPlayer p, String name) {
        if (name.isEmpty()) {
            return false;
        }
        boolean[] marked = {false};
        countProgress(p, (q, active, o) -> {
            if (o.type != EnumQuestTask.LOCATION || !o.targetName.equals(name) || active.found(o.index)) {
                return false;
            }
            active.setFound(o.index, name, true);
            if (q.showProgressInChat()) {
                p.sendSystemMessage(Component.translatable("quest.message.location.1",
                        Component.translatable(name), q.title()));
            }
            marked[0] = true;
            return true;
        });
        return marked[0];
    }

    // ---- shared ----

    /** Counts one event for one objective; true when the objective's progress changed. */
    @FunctionalInterface
    private interface ObjectiveCounter {
        boolean count(Quest q, ActiveQuest active, QuestObjective o);
    }

    /**
     * Offers each objective of the player's active quests to {@code counter} (quests missing from the registry are
     * skipped), with the 1.12.2 step rules: {@code Step} 2 skips a complete quest, {@code Step} 1 stops at the first
     * objective that was not done before this event. A quest whose progress changed is checked for completion.
     */
    private static void countProgress(ServerPlayer p, ObjectiveCounter counter) {
        PlayerQuestData data = p.getData(NpcAttachments.QUEST_DATA);
        QuestRegistry registry = QuestRegistry.get(p.level().getServer());
        for (int id : List.copyOf(data.active().keySet())) {
            ActiveQuest active = data.active().get(id);
            Quest q = registry.get(id);
            if (active == null || q == null || (q.step() == 2 && PlayerQuests.isComplete(p, q))) {
                continue;
            }
            boolean counted = false;
            boolean earlierDone = true;
            for (QuestObjective o : q.objectives()) {
                if (q.step() == 1 && !earlierDone) {
                    break;
                }
                earlierDone = PlayerQuests.progress(p, q, o) >= o.maxProgress;
                counted |= counter.count(q, active, o);
            }
            if (counted) {
                PlayerQuests.checkCompletion(p, id);
            }
        }
    }

    // ---- inventory poll ----

    /**
     * Every {@link #POLL_TICKS} ticks, checks the active quests with an ITEM objective (items may come from chests,
     * commands or pickups) or a DIALOG objective (a next quest started by a turn-in is not checked at its start).
     * Every {@link #RECHECK_TICKS} ticks, checks every active quest, as 1.12.2 did: an {@code Instant} quest left
     * complete (counts set by an import or lowered by a reload, a turn-in nested in another one's quest command, a
     * turn-in deferred while the player was dead) is turned in then.
     */
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.tickCount % POLL_TICKS != 0) {
            return;
        }
        boolean recheckAll = p.tickCount % RECHECK_TICKS == 0;
        PlayerQuestData data = p.getData(NpcAttachments.QUEST_DATA);
        if (data.active().isEmpty()) {
            return;
        }
        QuestRegistry registry = QuestRegistry.get(p.level().getServer());
        for (int id : List.copyOf(data.active().keySet())) {
            Quest q = registry.get(id);
            if (q != null && (recheckAll || PlayerQuests.hasItemOrDialogObjective(q))) {
                PlayerQuests.checkCompletion(p, id);
            }
        }
    }
}
