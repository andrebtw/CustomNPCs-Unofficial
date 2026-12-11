package noppes.npcs.dialog;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The dialogs a player has read and the options they chose, 1.12.2 {@code PlayerDialogData}. Stored as a
 * player data attachment ({@code NpcAttachments.DIALOG_DATA}) under the 1.12.2 key
 * {@code DialogData: [{Dialog:int, OptionRead:int[]}]}.
 */
public final class PlayerDialogData {

    private record Entry(int dialog, int[] options) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("Dialog").forGetter(Entry::dialog),
                Codec.INT_STREAM.xmap(s -> s.toArray(), java.util.stream.IntStream::of)
                        .optionalFieldOf("OptionRead", new int[0]).forGetter(Entry::options))
                .apply(i, Entry::new));
    }

    public static final MapCodec<PlayerDialogData> CODEC = Entry.CODEC.listOf().optionalFieldOf("DialogData", List.of())
            .xmap(PlayerDialogData::fromEntries, PlayerDialogData::toEntries);

    private final Map<Integer, Set<Integer>> read = new TreeMap<>();

    public boolean has(int dialogId) { return read.containsKey(dialogId); }

    public boolean unread(int dialogId) { return !has(dialogId); }

    /** Marks the dialog read; keeps the options already chosen. */
    public void read(int dialogId) { read.computeIfAbsent(dialogId, k -> new TreeSet<>()); }

    /** Records a chosen option; also marks the dialog read (1.12.2). */
    public void option(int dialogId, int optionId) {
        read.computeIfAbsent(dialogId, k -> new TreeSet<>()).add(optionId);
    }

    /** Forgets the dialog and its chosen options (1.12.2 {@code dialogsRead.remove}); false if it was not read. */
    public boolean remove(int dialogId) { return read.remove(dialogId) != null; }

    public Set<Integer> readIds() { return Set.copyOf(read.keySet()); }

    private static PlayerDialogData fromEntries(List<Entry> entries) {
        PlayerDialogData d = new PlayerDialogData();
        for (Entry e : entries) {
            Set<Integer> options = d.read.computeIfAbsent(e.dialog(), k -> new TreeSet<>());
            Arrays.stream(e.options()).forEach(options::add);
        }
        return d;
    }

    private static List<Entry> toEntries(PlayerDialogData d) {
        return d.read.entrySet().stream()
                .map(e -> new Entry(e.getKey(), e.getValue().stream().mapToInt(Integer::intValue).toArray())).toList();
    }
}
