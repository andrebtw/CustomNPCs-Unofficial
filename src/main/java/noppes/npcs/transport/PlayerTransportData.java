package noppes.npcs.transport;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * The transport locations a player has unlocked, 1.12.2 {@code PlayerTransportData}. Stored as a player data
 * attachment ({@code NpcAttachments.TRANSPORT_DATA}) under the 1.12.2 key {@code TransportData: [{Transport:int}]}.
 */
public final class PlayerTransportData {

    private record Entry(int transport) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Transport").forGetter(Entry::transport)).apply(i, Entry::new));
    }

    public static final MapCodec<PlayerTransportData> CODEC =
            Entry.CODEC.listOf().optionalFieldOf("TransportData", List.of()).xmap(entries -> {
                PlayerTransportData data = new PlayerTransportData();
                entries.forEach(e -> data.unlocked.add(e.transport()));
                return data;
            }, data -> data.unlocked.stream().map(Entry::new).toList());

    private final Set<Integer> unlocked = new TreeSet<>();

    public boolean has(int id) { return unlocked.contains(id); }

    /** False when the location was already unlocked. */
    public boolean add(int id) { return unlocked.add(id); }

    public boolean remove(int id) { return unlocked.remove(id); }

    public Set<Integer> ids() { return Set.copyOf(unlocked); }

    public boolean isEmpty() { return unlocked.isEmpty(); }
}
