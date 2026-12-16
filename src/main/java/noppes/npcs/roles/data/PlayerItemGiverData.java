package noppes.npcs.roles.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What a player got from item givers, by item giver id (1.12.2 {@code PlayerItemGiverData}). Stored as the player
 * attachment {@code item_giver_data} under the 1.12.2 keys {@code ItemGiversList: [{Slot: id, Long: time}]} (wall-clock
 * millis for a timer or once giver, the world day for a daily one) and {@code ItemGiverChained: [{Slot: id, Integer:
 * index}]}, plus {@code ItemGiversImported: [I; id...]}: the times set by the 1.12.2 import, which a daily giver turns
 * into the current day (1.12.2 kept both kinds in one long, so an imported time is the import millis).
 */
public final class PlayerItemGiverData {

    private record Time(int id, long time) {
        static final Codec<Time> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Slot").forGetter(Time::id),
                Codec.LONG.fieldOf("Long").forGetter(Time::time)).apply(i, Time::new));
    }

    private record Index(int id, int index) {
        static final Codec<Index> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Slot").forGetter(Index::id),
                Codec.INT.fieldOf("Integer").forGetter(Index::index)).apply(i, Index::new));
    }

    private static final Codec<List<Integer>> ID_ARRAY =
            Codec.INT_STREAM.xmap(s -> s.boxed().toList(), ids -> ids.stream().mapToInt(Integer::intValue));

    public static final MapCodec<PlayerItemGiverData> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Index.CODEC.listOf().optionalFieldOf("ItemGiverChained", List.of())
                    .forGetter(d -> d.chained.entrySet().stream().map(e -> new Index(e.getKey(), e.getValue())).toList()),
            Time.CODEC.listOf().optionalFieldOf("ItemGiversList", List.of())
                    .forGetter(d -> d.times.entrySet().stream().map(e -> new Time(e.getKey(), e.getValue())).toList()),
            ID_ARRAY.optionalFieldOf("ItemGiversImported", List.of()).forGetter(d -> List.copyOf(d.imported))
    ).apply(i, (chained, times, imported) -> {
        PlayerItemGiverData data = new PlayerItemGiverData();
        chained.forEach(e -> data.chained.put(e.id(), e.index()));
        times.forEach(e -> data.times.put(e.id(), e.time()));
        imported.stream().filter(data.times::containsKey).forEach(data.imported::add);
        return data;
    }));

    private final Map<Integer, Long> times = new TreeMap<>();
    private final Map<Integer, Integer> chained = new TreeMap<>();
    private final Set<Integer> imported = new TreeSet<>();

    /** The time recorded for the giver; empty when the player never got anything from it. */
    public OptionalLong time(int id) {
        Long time = times.get(id);
        return time == null ? OptionalLong.empty() : OptionalLong.of(time);
    }

    /** Records a gift's time (millis or day); the entry is no longer an imported one. */
    public void setTime(int id, long time) {
        times.put(id, time);
        imported.remove(id);
    }

    /** Records a time read by the 1.12.2 import: the import millis, marked imported. */
    public void setImportedTime(int id, long millis) {
        times.put(id, millis);
        imported.add(id);
    }

    public boolean isImported(int id) {
        return imported.contains(id);
    }

    public void clearImported(int id) {
        imported.remove(id);
    }

    /** The chained giver's next slot for this player; 0 when none is recorded. */
    public int index(int id) {
        return chained.getOrDefault(id, 0);
    }

    public void setIndex(int id, int index) {
        chained.put(id, index);
    }

    /** True when a chained index is recorded for the giver. */
    public boolean hasIndex(int id) {
        return chained.containsKey(id);
    }
}
