package noppes.npcs.entity;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Pure parts of the NPC home (1.12.2 {@code getStartXPos}/{@code getStartZPos} and the
 * {@code HomeDimensionId} int, which 1.12.2 kept for the three vanilla dimensions).
 */
public final class NpcHome {

    public static final String OVERWORLD = "minecraft:overworld";
    public static final String NETHER = "minecraft:the_nether";
    public static final String END = "minecraft:the_end";

    private NpcHome() {}

    /** 1.12.2 {@code startPos + bodyOffset / 10}: offset 5 is the block centre. */
    public static double offset(int block, float bodyOffset) {
        return block + bodyOffset / 10.0d;
    }

    /** The 1.12.2 dimension id of a vanilla dimension (0 overworld, -1 nether, 1 end); empty for others. */
    public static OptionalInt legacyDimensionId(String dimension) {
        return switch (dimension) {
            case OVERWORLD -> OptionalInt.of(0);
            case NETHER -> OptionalInt.of(-1);
            case END -> OptionalInt.of(1);
            default -> OptionalInt.empty();
        };
    }

    /** The dimension a 1.12.2 {@code HomeDimensionId} names; empty for ids that were not vanilla. */
    public static Optional<String> dimensionForLegacyId(int id) {
        return switch (id) {
            case 0 -> Optional.of(OVERWORLD);
            case -1 -> Optional.of(NETHER);
            case 1 -> Optional.of(END);
            default -> Optional.empty();
        };
    }
}
