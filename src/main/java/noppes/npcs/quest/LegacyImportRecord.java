package noppes.npcs.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * What {@link LegacyPlayerImport} did for a player: when (epoch millis) and which sections of the 1.12.2 files it
 * handled. Saved as {@code {LegacyImport: long, LegacyImportSections: [string]}}; a record saved by 2d-3 has no
 * section list and handled {@link #SECTIONS_2D3} (ruling P4).
 */
public record LegacyImportRecord(long time, Set<String> sections) {

    /** The sections 2d-3 imported before the list was saved. */
    public static final Set<String> SECTIONS_2D3 = Set.of("dialogs", "quests", "factions");

    public static final MapCodec<LegacyImportRecord> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.LONG.fieldOf("LegacyImport").forGetter(LegacyImportRecord::time),
            Codec.STRING.listOf().optionalFieldOf("LegacyImportSections")
                    .forGetter(r -> Optional.of(List.copyOf(new TreeSet<>(r.sections()))))
    ).apply(i, (time, sections) -> new LegacyImportRecord(time, sections.<Set<String>>map(Set::copyOf)
            .orElse(SECTIONS_2D3))));

    public LegacyImportRecord {
        sections = Set.copyOf(sections);
    }

    /** This record with {@code more} sections added, at {@code now}. */
    public LegacyImportRecord with(Set<String> more, long now) {
        Set<String> all = new TreeSet<>(sections);
        all.addAll(more);
        return new LegacyImportRecord(now, all);
    }
}
