package noppes.npcs.roles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import noppes.npcs.availability.Availability;
import noppes.npcs.entity.EntityCustomNpc;
import noppes.npcs.quest.PlayerQuests;
import noppes.npcs.quest.Quest;
import noppes.npcs.quest.QuestRegistry;
import noppes.npcs.util.NpcLines;

/**
 * The conversation (1.12.2 {@code JobConversation}): NPCs named in the lines talk to each other in front of the
 * players around. After {@code ConversationDelay} ticks, when every speaker name (ignoring case) is a living NPC within
 * 10 blocks that is neither killed nor attacking (looked for again every 20 ticks otherwise), and in mode on only when
 * a player is within {@code ConversationRange} (looked for every 10 ticks), the first non-empty line is said, then each
 * next one after its own delay. A line is said by its NPC to every player in range who meets the availability; a
 * speaker killed or attacking ends the conversation. After the last line the quest starts for every such player who
 * can accept it. The conversation restarts after the general delay. Timing counts NPC ticks, since the goal selector
 * does not ask every tick.
 */
public final class JobConversation extends JobInterface {

    /** One line: its slot, the text, the speaking NPC's name, an optional sound id and the delay before it. */
    public record ConversationLine(int slot, String text, String npc, String sound, int delay) {

        /** A line with no speaker or no text is skipped. */
        public boolean isEmpty() {
            return npc.isEmpty() || text.isEmpty();
        }
    }

    private static final int SPEAKER_RADIUS = 10;
    private static final int RECHECK_SPEAKERS = 20;
    private static final int RECHECK_PLAYERS = 10;
    private static final int RESET_DELAY = 60;

    private Availability availability = Availability.load(new CompoundTag());
    private final TreeMap<Integer, ConversationLine> lines = new TreeMap<>();
    private final List<String> names = new ArrayList<>();
    private final Map<String, EntityCustomNpc> speakers = new HashMap<>();
    private int quest = -1;
    private int generalDelay = 400;
    private int range = 20;
    private boolean mode;

    @Nullable
    private ConversationLine nextLine;
    private boolean hasStarted;
    /** The NPC tick the next look for speakers (and, in mode on, players) is allowed at. */
    private int nextCheck;
    /** The NPC tick {@link #nextLine} is due at. */
    private int nextAt;

    public JobConversation(EntityCustomNpc npc) {
        super(npc);
    }

    @Override
    public JobType type() {
        return JobType.CONVERSATION;
    }

    public Map<Integer, ConversationLine> lines() {
        return Collections.unmodifiableMap(lines);
    }

    public boolean mode() {
        return mode;
    }

    public int quest() {
        return quest;
    }

    public int generalDelay() {
        return generalDelay;
    }

    public int range() {
        return range;
    }

    /** True while a conversation is running (1.12.2 {@code isWorking}). */
    public boolean isWorking() {
        return hasStarted;
    }

    @Override
    public void load(ValueInput in) {
        CompoundTag root = root(in);
        availability = Availability.load(root.getCompoundOrEmpty("ConversationAvailability"));
        quest = root.getIntOr("ConversationQuest", 0);
        generalDelay = root.getIntOr("ConversationDelay", 0);
        range = root.getIntOr("ConversationRange", 0);
        // 1.12.2 "OLD": the mode was an int
        mode = root.get("ConversationMode") instanceof IntTag old ? old.intValue() != 0
                : root.getBooleanOr("ConversationMode", false);
        names.clear();
        lines.clear();
        ListTag list = root.getListOrEmpty("ConversationLines");
        for (int i = 0; i < list.size(); i++) {
            CompoundTag tag = list.getCompoundOrEmpty(i);
            ConversationLine line = new ConversationLine(tag.getIntOr("Slot", 0), tag.getStringOr("Line", ""),
                    tag.getStringOr("Npc", ""), tag.getStringOr("Sound", ""), tag.getIntOr("Delay", 0));
            String name = line.npc().toLowerCase(Locale.ROOT);
            if (!name.isEmpty() && !names.contains(name)) {
                names.add(name);
            }
            lines.put(line.slot(), line);
        }
        hasStarted = false;
        nextLine = null;
        speakers.clear();
        nextCheck = npc.tickCount + generalDelay;
    }

    @Override
    public void save(ValueOutput out) {
        CompoundTag tag = new CompoundTag();
        tag.put("ConversationAvailability", availability.save());
        tag.putInt("ConversationQuest", quest);
        tag.putInt("ConversationDelay", generalDelay);
        tag.putInt("ConversationRange", range);
        tag.putBoolean("ConversationMode", mode);
        ListTag list = new ListTag();
        for (ConversationLine line : lines.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Slot", line.slot());
            entry.putString("Line", line.text());
            entry.putString("Npc", line.npc());
            entry.putString("Sound", line.sound());
            entry.putInt("Delay", line.delay());
            list.add(entry);
        }
        tag.put("ConversationLines", list);
        Quest q = questToStart();
        if (q != null) {
            tag.putString("ConversationQuestTitle", q.title());
        }
        out.store(ROOT, tag);
    }

    /** The quest started at the end, or null when none is set or the id is unknown. */
    @Nullable
    private Quest questToStart() {
        MinecraftServer server = npc.level().getServer();
        return server == null ? null : QuestRegistry.get(server).get(quest);
    }

    @Override
    public boolean aiShouldExecute() {
        if (lines.isEmpty() || npc.isKilled() || npc.isAttacking() || npc.tickCount < nextCheck) {
            return false;
        }
        if (!findSpeakers()) {
            nextCheck = npc.tickCount + RECHECK_SPEAKERS;
            return false;
        }
        if (mode && !hasStarted && playersInRange().isEmpty()) {
            nextCheck = npc.tickCount + RECHECK_PLAYERS;
            return false;
        }
        nextLine = firstLine();
        if (nextLine == null) {
            nextCheck = npc.tickCount + RECHECK_SPEAKERS;
        }
        return nextLine != null;
    }

    @Override
    public boolean aiContinueExecute() {
        for (EntityCustomNpc speaker : speakers.values()) {
            if (speaker.isRemoved() || !speaker.isAlive() || speaker.isKilled() || speaker.isAttacking()) {
                return false;
            }
        }
        return nextLine != null;
    }

    @Override
    public void aiStartExecuting() {
        hasStarted = true;
        nextAt = npc.tickCount;
    }

    @Override
    public void aiUpdateTask() {
        if (nextLine == null || npc.tickCount < nextAt) {
            return;
        }
        say(nextLine);
        nextLine = lineAfter(nextLine);
        if (nextLine != null) {
            nextAt = npc.tickCount + nextLine.delay();
        } else {
            startQuest();
        }
    }

    @Override
    public void stop() {
        nextLine = null;
        hasStarted = false;
        nextCheck = npc.tickCount + generalDelay;
    }

    @Override
    public void killed() {
        reset();
    }

    @Override
    public void reset() {
        stop();
        nextCheck = npc.tickCount + RESET_DELAY;
    }

    /** Fills {@link #speakers}; true when every name is an NPC within 10 blocks that is not killed or attacking. */
    private boolean findSpeakers() {
        speakers.clear();
        for (EntityCustomNpc other : npc.level().getEntitiesOfClass(EntityCustomNpc.class,
                npc.getBoundingBox().inflate(SPEAKER_RADIUS))) {
            String name = other.display.getName().toLowerCase(Locale.ROOT);
            if (!other.isKilled() && !other.isAttacking() && names.contains(name)) {
                speakers.put(name, other);
            }
        }
        return names.size() == speakers.size();
    }

    private List<ServerPlayer> playersInRange() {
        return npc.level().getEntitiesOfClass(ServerPlayer.class, npc.getBoundingBox().inflate(range));
    }

    @Nullable
    private ConversationLine firstLine() {
        for (ConversationLine line : lines.values()) {
            if (!line.isEmpty()) {
                return line;
            }
        }
        return null;
    }

    @Nullable
    private ConversationLine lineAfter(ConversationLine current) {
        for (ConversationLine line : lines.tailMap(current.slot(), false).values()) {
            if (!line.isEmpty()) {
                return line;
            }
        }
        return null;
    }

    private void say(ConversationLine line) {
        EntityCustomNpc speaker = speakers.get(line.npc().toLowerCase(Locale.ROOT));
        if (speaker == null) {
            return;
        }
        for (ServerPlayer player : playersInRange()) {
            if (availability.isAvailable(player)) {
                NpcLines.say(speaker, player, line.text(), line.sound());
            }
        }
    }

    private void startQuest() {
        Quest q = questToStart();
        if (q == null) {
            return;
        }
        for (ServerPlayer player : playersInRange()) {
            if (availability.isAvailable(player)) {
                PlayerQuests.start(player, q, false);
            }
        }
    }
}
