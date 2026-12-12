package noppes.npcs.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.TreeMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * A player's active and finished quests, 1.12.2 {@code PlayerQuestData}. Stored as a player data attachment
 * ({@code NpcAttachments.QUEST_DATA}) under the 1.12.2 key
 * {@code QuestData: {ActiveQuests: [{Quest, QuestCompleted, StartIn, ExtraData}], CompletedQuests: [{Quest, Date}]}}.
 * Nothing here consults the quest registry: an active quest whose quest no longer exists is kept.
 */
public final class PlayerQuestData {

    /** One active quest. {@link #extra} is the 1.12.2 {@code ExtraData} compound, kept whole. */
    public static final class ActiveQuest {
        public boolean completed;
        public long startedAt;
        public CompoundTag extra = new CompoundTag();

        /** Kill count of the objective (1.12.2 {@code Targets[{Slot, Value, ObjectPos}]}), 0 when none yet. */
        public int count(int index) {
            CompoundTag e = entry("Targets", index);
            return e == null ? 0 : e.getIntOr("Value", 0);
        }

        public void setCount(int index, String target, int value) {
            CompoundTag e = entryOrNew("Targets", index);
            e.putString("Slot", target);
            e.putInt("Value", value);
        }

        /** Crafted amount of the objective (1.12.2 {@code Crafts[{Item, Value, ObjectPos}]}), 0 when none yet. */
        public int crafted(int index) {
            CompoundTag e = entry("Crafts", index);
            return e == null ? 0 : e.getIntOr("Value", 0);
        }

        /** The item stays a raw compound: the caller compares it with the registries. */
        public void setCrafted(int index, CompoundTag item, int value) {
            CompoundTag e = entryOrNew("Crafts", index);
            e.put("Item", item.copy());
            e.putInt("Value", value);
        }

        /** Whether the objective's location was found (1.12.2 {@code Locations[{Location, Found, ObjectPos}]}). */
        public boolean found(int index) {
            CompoundTag e = entry("Locations", index);
            return e != null && e.getBooleanOr("Found", false);
        }

        public void setFound(int index, String location, boolean found) {
            CompoundTag e = entryOrNew("Locations", index);
            e.putString("Location", location);
            e.putBoolean("Found", found);
        }

        private CompoundTag entry(String list, int index) {
            for (Tag t : extra.getListOrEmpty(list)) {
                if (t instanceof CompoundTag c && c.getIntOr("ObjectPos", 0) == index) { return c; }
            }
            return null;
        }

        private CompoundTag entryOrNew(String list, int index) {
            CompoundTag existing = entry(list, index);
            if (existing != null) { return existing; }
            ListTag tags = extra.get(list) instanceof ListTag l ? l : new ListTag();
            CompoundTag created = new CompoundTag();
            created.putInt("ObjectPos", index);
            tags.add(created);
            extra.put(list, tags);
            return created;
        }
    }

    private record Active(int quest, boolean completed, long startedAt, CompoundTag extra) {
        static final Codec<Active> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Quest").forGetter(Active::quest),
                Codec.BOOL.optionalFieldOf("QuestCompleted", false).forGetter(Active::completed),
                Codec.LONG.optionalFieldOf("StartIn", 0L).forGetter(Active::startedAt),
                CompoundTag.CODEC.optionalFieldOf("ExtraData", new CompoundTag()).forGetter(Active::extra))
                .apply(i, Active::new));
    }

    private record Finished(int quest, long date) {
        static final Codec<Finished> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Quest").forGetter(Finished::quest),
                Codec.LONG.optionalFieldOf("Date", 0L).forGetter(Finished::date)).apply(i, Finished::new));
    }

    private record Lists(List<Active> active, List<Finished> finished) {
        static final Codec<Lists> CODEC = RecordCodecBuilder.create(i -> i.group(
                Active.CODEC.listOf().optionalFieldOf("ActiveQuests", List.of()).forGetter(Lists::active),
                Finished.CODEC.listOf().optionalFieldOf("CompletedQuests", List.of()).forGetter(Lists::finished))
                .apply(i, Lists::new));
    }

    public static final MapCodec<PlayerQuestData> CODEC = Lists.CODEC.fieldOf("QuestData")
            .xmap(PlayerQuestData::fromLists, PlayerQuestData::toLists);

    private final Map<Integer, ActiveQuest> active = new TreeMap<>();
    private final Map<Integer, Long> finished = new TreeMap<>();

    /** The active quests by quest id (live map). */
    public Map<Integer, ActiveQuest> active() { return active; }

    public boolean isFinished(int questId) { return finished.containsKey(questId); }

    public OptionalLong finishedAt(int questId) {
        Long date = finished.get(questId);
        return date == null ? OptionalLong.empty() : OptionalLong.of(date);
    }

    public void markFinished(int questId, long when) { finished.put(questId, when); }

    public boolean removeFinished(int questId) { return finished.remove(questId) != null; }

    /** True when the player has no active and no finished quest. */
    public boolean isEmpty() { return active.isEmpty() && finished.isEmpty(); }

    public void clear() {
        active.clear();
        finished.clear();
    }

    private static PlayerQuestData fromLists(Lists lists) {
        PlayerQuestData d = new PlayerQuestData();
        for (Active a : lists.active()) {
            ActiveQuest q = new ActiveQuest();
            q.completed = a.completed();
            q.startedAt = a.startedAt();
            q.extra = a.extra().copy();
            d.active.put(a.quest(), q);
        }
        // 1.12.2 dropped a finished entry that is also active
        for (Finished f : lists.finished()) {
            if (!d.active.containsKey(f.quest())) { d.finished.put(f.quest(), f.date()); }
        }
        return d;
    }

    private static Lists toLists(PlayerQuestData d) {
        return new Lists(
                d.active.entrySet().stream().map(e -> new Active(e.getKey(), e.getValue().completed,
                        e.getValue().startedAt, e.getValue().extra.copy())).toList(),
                d.finished.entrySet().stream().map(e -> new Finished(e.getKey(), e.getValue())).toList());
    }
}
